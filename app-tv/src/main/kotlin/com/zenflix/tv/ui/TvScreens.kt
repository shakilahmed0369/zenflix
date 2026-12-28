package com.zenflix.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.TitleCard
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.BrowseViewModel
import com.zenflix.core.ui.vm.HomeViewModel
import com.zenflix.core.ui.vm.LibraryViewModel
import com.zenflix.core.ui.vm.SearchMediaType
import com.zenflix.core.ui.vm.SearchSort
import com.zenflix.core.ui.vm.SearchViewModel
import com.zenflix.core.ui.vm.SearchYearRange
import com.zenflix.core.ui.vm.TonightViewModel

@Composable
fun TvFocusPosterCard(
    card: TitleCard,
    onClick: () -> Unit,
    rankNumber: Int? = null,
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
        modifier = modifier.width(142.dp)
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
    val isLite = LocalLiteMode.current

    if (state.isLoading && state.rails.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = ZenflixColors.Primary)
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        // 10-foot Hero Spotlight
        val hero = state.heroItems.firstOrNull()
        if (hero != null) {
            item(key = "tv_hero") {
                val backdropUrl = ImageUrlResolver.resolveBackdrop(hero.backdrop, 1280)
                    ?: ImageUrlResolver.resolvePoster(hero.poster, 480)
                val logoUrl = ImageUrlResolver.resolveLogo(hero.logo, 400)
                val accent = parseHexColorOrDefault(hero.accentHex, ZenflixColors.Primary)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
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
                            .padding(horizontal = 48.dp, vertical = 24.dp)
                            .width(480.dp)
                    ) {
                        if (logoUrl != null) {
                            AsyncImage(
                                model = logoUrl,
                                contentDescription = hero.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(74.dp).width(280.dp)
                            )
                        } else {
                            Text(hero.title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = listOfNotNull(
                                hero.year.takeIf { it > 0 }?.toString(),
                                hero.genres.take(3).joinToString(" · ").takeIf { it.isNotBlank() },
                                hero.rating?.let { "★ %.1f".format(it) }
                            ).joinToString("  •  "),
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 14.sp
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Button(
                                onClick = {
                                    onPlayTitle(hero.id, if (hero.isSeries) 1 else null, if (hero.isSeries) 1 else null)
                                },
                                colors = ButtonDefaults.colors(containerColor = accent, contentColor = Color.Black)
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
                        modifier = Modifier.padding(horizontal = 48.dp, vertical = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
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
                                modifier = Modifier.width(240.dp)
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
            TvHomeRailSection(rail = rail, onOpenTitle = onOpenTitle)
        }
    }
}

@Composable
private fun TvHomeRailSection(rail: HomeRail, onOpenTitle: (String) -> Unit) {
    Column(Modifier.padding(top = 16.dp)) {
        Text(
            text = rail.title,
            color = Color.White,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 10.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            itemsIndexed(rail.items, key = { _, item -> "${rail.id}_${item.id}" }) { idx, item ->
                TvFocusPosterCard(
                    card = item,
                    rankNumber = if (rail.isRanked) idx + 1 else null,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(horizontal = 48.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Browse Catalog (${state.total})", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Button(onClick = vm::pickSurprise) {
                Icon(Icons.Filled.Casino, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Surprise Me")
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    onClick = { vm.applyFilter { it.copy(type = t, cat = c) } },
                    content = { Text(label) }
                )
            }
            items(listOf("popular" to "Popular", "rating" to "Top Rated", "new" to "Newest")) { (s, label) ->
                FilterChip(
                    selected = state.filter.sort == s,
                    onClick = { vm.applyFilter { it.copy(sort = s) } },
                    content = { Text(label) }
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        if (state.isLoading && state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(146.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                items(state.items, key = { it.id }) { card ->
                    TvFocusPosterCard(card = card, onClick = { onOpenTitle(card.id) })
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
    val displayed = state.displayedResults

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(horizontal = 48.dp, vertical = 20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChange,
                placeholder = { Text("Search movies, TV, anime, cast...") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            if (!state.filter.isDefault) {
                OutlinedButton(onClick = vm::resetFilters) {
                    Text("Reset (${state.filter.activeCount})")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(SearchMediaType.entries) { mediaType ->
                FilterChip(
                    selected = state.filter.type == mediaType,
                    onClick = { vm.updateFilter { it.copy(type = mediaType) } },
                    content = { Text(mediaType.label) }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.uhdOnly,
                    onClick = { vm.updateFilter { it.copy(uhdOnly = !it.uhdOnly) } },
                    content = { Text("4K UHD") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.minRating == 7.0,
                    onClick = {
                        vm.updateFilter {
                            it.copy(minRating = if (it.minRating == 7.0) null else 7.0)
                        }
                    },
                    content = { Text("7+ ★") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.playableOnly,
                    onClick = { vm.updateFilter { it.copy(playableOnly = !it.playableOnly) } },
                    content = { Text("Playable") }
                )
            }
            items(SearchYearRange.entries.filter { it != SearchYearRange.ANY }) { yr ->
                FilterChip(
                    selected = state.filter.yearRange == yr,
                    onClick = {
                        vm.updateFilter {
                            it.copy(yearRange = if (it.yearRange == yr) SearchYearRange.ANY else yr)
                        }
                    },
                    content = { Text(yr.label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(SearchSort.entries) { sortOpt ->
                FilterChip(
                    selected = state.filter.sort == sortOpt,
                    onClick = { vm.updateFilter { it.copy(sort = sortOpt) } },
                    content = { Text("Sort: ${sortOpt.label}") }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.genre.isBlank(),
                    onClick = { vm.updateFilter { it.copy(genre = "") } },
                    content = { Text("All Genres") }
                )
            }
            items(state.availableGenres) { genre ->
                FilterChip(
                    selected = state.filter.genre.equals(genre, ignoreCase = true),
                    onClick = {
                        vm.updateFilter {
                            it.copy(genre = if (it.genre.equals(genre, ignoreCase = true)) "" else genre)
                        }
                    },
                    content = { Text(genre) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        if (state.query.trim().length >= 2) {
            val summary = if (!state.filter.isDefault && state.rawDisplayedCount > 0) {
                "${displayed.size} of ${state.rawDisplayedCount} matches"
            } else {
                "${displayed.size} results"
            }
            Text(summary, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
        }

        if (state.isSearching && displayed.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.query.trim().length >= 2 && displayed.isEmpty()) {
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
                    Button(onClick = vm::resetFilters) {
                        Text("Reset Filters")
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(146.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                items(displayed, key = { it.id }) { card ->
                    TvFocusPosterCard(card = card, onClick = {
                        vm.commitSearch(state.query)
                        onOpenTitle(card.id)
                    })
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
    onOpenTitle: (String) -> Unit
) {
    val tState by tonightVm.uiState.collectAsStateWithLifecycle()
    val lState by libraryVm.uiState.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tonight Picker", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Button(onClick = tonightVm::rollPicks) { Text("Spin 5 Picks") }
            }
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(tState.picks, key = { it.id }) { card ->
                    TvFocusPosterCard(card = card, onClick = { onOpenTitle(card.id) })
                }
            }
        }

        item {
            Text("Profiles (${lState.profiles.size}/5) — Active: ${lState.activeProfile.name}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(lState.profiles, key = { it.id }) { p ->
                    FilterChip(
                        selected = p.id == lState.activeProfile.id,
                        onClick = { libraryVm.switchProfile(p.id) },
                        content = { Text(if (p.isKids) "${p.name} (Kids)" else p.name) }
                    )
                }
            }
        }

        item {
            Text("Saved Library (${lState.libraryItems.size})", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                items(lState.libraryItems, key = { it.titleId }) { entry ->
                    entry.titleSnapshot?.let { card ->
                        TvFocusPosterCard(card = card, onClick = { onOpenTitle(card.id) })
                    }
                }
            }
        }

        item {
            Text("TV Performance Mode", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(LiteGraphicsMode.entries) { mode ->
                    FilterChip(
                        selected = lState.settings.liteGraphicsMode == mode,
                        onClick = { libraryVm.setLiteMode(mode) },
                        content = { Text(mode.label) }
                    )
                }
            }
        }
    }
}
