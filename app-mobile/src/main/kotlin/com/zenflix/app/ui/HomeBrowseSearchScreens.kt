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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import coil3.compose.AsyncImage
import com.zenflix.core.model.AppUpdateInfo
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.TitleCard
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.ContinueWatchingCard
import com.zenflix.core.ui.components.PosterCard
import com.zenflix.core.ui.components.formatDurationMinutes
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

    if (state.isLoading && state.rails.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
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
            Button(onClick = vm::loadHome) { Text("Retry") }
        }
        return
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 24.dp)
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
                                    imageVector = Icons.Filled.SystemUpdate,
                                    contentDescription = "Update ${availableUpdate.versionTag} available",
                                    tint = ZenflixColors.Secondary
                                )
                            }
                        }
                    }
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Filled.Search, contentDescription = "Search", tint = ZenflixColors.OnSurface)
                    }
                    Surface(
                        color = Color.hsl(state.activeProfile.avatarHue.toFloat(), 0.6f, 0.45f),
                        shape = CircleShape,
                        modifier = Modifier
                            .size(34.dp)
                            .clickable(onClick = onOpenProfiles)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = state.activeProfile.name.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Quick Category Pills (Netflix + Flicx style)
        item(key = "quick_cats") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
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
                    SuggestionChip(
                        onClick = { onOpenBrowseCategory(t, c, "") },
                        label = { Text(label, color = ZenflixColors.OnSurface, fontSize = 12.sp) }
                    )
                }
            }
        }

        // Hero Carousel
        if (state.heroItems.isNotEmpty()) {
            item(key = "hero") {
                val pagerState = rememberPagerState(pageCount = { state.heroItems.size })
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
                                .padding(horizontal = 12.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ZenflixColors.SurfaceCard)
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
                                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play", fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(onClick = { onOpenTitle(item.id) }) {
                                        Text("Details", color = Color.White)
                                    }
                                }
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
                            SuggestionChip(
                                onClick = { onOpenBrowseCategory("", "", genre.lowercase()) },
                                label = { Text(genre, color = ZenflixColors.OnSurface) }
                            )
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
                    Text("${state.total} titles", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = vm::pickSurprise) {
                    Icon(Icons.Filled.Casino, contentDescription = "Surprise Me", tint = ZenflixColors.Secondary)
                }
                IconButton(onClick = { showFilterSheet = true }) {
                    Icon(Icons.Filled.FilterList, contentDescription = "Filters", tint = Color.White)
                }
            }
        }

        // Quick Type Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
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
                FilterChip(
                    selected = selected,
                    onClick = { vm.applyFilter { it.copy(type = t, cat = c) } },
                    label = { Text(label) }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (state.isLoading && state.items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(12.dp),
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
                        FilterChip(
                            selected = state.filter.sort == key,
                            onClick = { vm.applyFilter { it.copy(sort = key) } },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Minimum Rating", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("" to "Any", "6" to "6+", "7" to "7+", "8" to "8+")) { (valStr, label) ->
                        FilterChip(
                            selected = state.filter.minRating == valStr,
                            onClick = { vm.applyFilter { it.copy(minRating = valStr) } },
                            label = { Text(label) }
                        )
                    }
                }
                Text("Genre", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val genres = listOf("", "action", "adventure", "animation", "comedy", "crime", "drama", "fantasy", "horror", "mystery", "romance", "sci-fi", "thriller")
                    items(genres) { g ->
                        FilterChip(
                            selected = state.filter.genre == g,
                            onClick = { vm.applyFilter { it.copy(genre = g) } },
                            label = { Text(if (g.isEmpty()) "All" else g.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
                Text("Awards", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("" to "Any", "oscar" to "Oscar", "emmy" to "Emmy", "bafta" to "BAFTA")) { (k, label) ->
                        FilterChip(
                            selected = state.filter.award == k,
                            onClick = { vm.applyFilter { it.copy(award = k) } },
                            label = { Text(label) }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = vm::onQueryChange,
                placeholder = { Text("Search titles, actors, anime...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { vm.onQueryChange("") }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = { showFilterSheet = true },
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (state.filter.isDefault) ZenflixColors.Surface
                        else ZenflixColors.Primary.copy(alpha = 0.22f)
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
                        Icons.Filled.FilterList,
                        contentDescription = "Search Filters",
                        tint = if (state.filter.isDefault) Color.White else ZenflixColors.Primary
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(SearchMediaType.entries) { mediaType ->
                FilterChip(
                    selected = state.filter.type == mediaType,
                    onClick = { vm.updateFilter { it.copy(type = mediaType) } },
                    label = { Text(mediaType.label) }
                )
            }
            item {
                FilterChip(
                    selected = state.filter.uhdOnly,
                    onClick = { vm.updateFilter { it.copy(uhdOnly = !it.uhdOnly) } },
                    label = { Text("4K UHD") }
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
                    label = { Text("7+ ★") }
                )
            }
            if (state.filter.genre.isNotBlank()) {
                item {
                    FilterChip(
                        selected = true,
                        onClick = { vm.updateFilter { it.copy(genre = "") } },
                        label = { Text("${state.filter.genre} ×") }
                    )
                }
            }
            if (state.filter.yearRange != SearchYearRange.ANY) {
                item {
                    FilterChip(
                        selected = true,
                        onClick = { vm.updateFilter { it.copy(yearRange = SearchYearRange.ANY) } },
                        label = { Text("${state.filter.yearRange.label} ×") }
                    )
                }
            }
            if (!state.filter.isDefault) {
                item {
                    SuggestionChip(
                        onClick = vm::resetFilters,
                        label = { Text("Reset") }
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (state.query.trim().length < 2) {
            if (recents.isNotEmpty()) {
                Text("Recent Searches", color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(recents) { q ->
                        SuggestionChip(
                            onClick = { vm.onQueryChange(q) },
                            label = { Text(q) }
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
            val countLabel = if (!state.filter.isDefault && state.rawDisplayedCount > 0) {
                "${displayed.size} of ${state.rawDisplayedCount} results"
            } else {
                "${displayed.size} results"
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

            if (state.isSearching && displayed.isEmpty()) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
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
                        FilterChip(
                            selected = state.filter.type == mediaType,
                            onClick = { vm.updateFilter { it.copy(type = mediaType) } },
                            label = { Text(mediaType.label) }
                        )
                    }
                }

                Text("Sort By", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchSort.entries) { sortOpt ->
                        FilterChip(
                            selected = state.filter.sort == sortOpt,
                            onClick = { vm.updateFilter { it.copy(sort = sortOpt) } },
                            label = { Text(sortOpt.label) }
                        )
                    }
                }

                Text("Genre", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = state.filter.genre.isBlank(),
                            onClick = { vm.updateFilter { it.copy(genre = "") } },
                            label = { Text("All") }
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
                            label = { Text(genre) }
                        )
                    }
                }

                Text("Release Year", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SearchYearRange.entries) { yr ->
                        FilterChip(
                            selected = state.filter.yearRange == yr,
                            onClick = { vm.updateFilter { it.copy(yearRange = yr) } },
                            label = { Text(yr.label) }
                        )
                    }
                }

                Text("Minimum Rating", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(null to "Any", 6.0 to "6+", 7.0 to "7+", 8.0 to "8+")) { (ratingVal, label) ->
                        FilterChip(
                            selected = state.filter.minRating == ratingVal,
                            onClick = { vm.updateFilter { it.copy(minRating = ratingVal) } },
                            label = { Text(label) }
                        )
                    }
                }

                Text("Quality & Availability", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = state.filter.uhdOnly,
                        onClick = { vm.updateFilter { it.copy(uhdOnly = !it.uhdOnly) } },
                        label = { Text("4K UHD Only") }
                    )
                    FilterChip(
                        selected = state.filter.playableOnly,
                        onClick = { vm.updateFilter { it.copy(playableOnly = !it.playableOnly) } },
                        label = { Text("Playable Only") }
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
            .clip(RoundedCornerShape(10.dp))
            .background(ZenflixColors.Surface)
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
