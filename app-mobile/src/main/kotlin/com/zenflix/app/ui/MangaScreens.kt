package com.zenflix.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Size
import com.zenflix.core.model.ADULT_MANGA_GENRES
import com.zenflix.core.model.MANGA_EXACT_YEARS
import com.zenflix.core.model.MANGA_GENRE_OPTIONS
import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaDemographicFilter
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaDiscoveryPreset
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProgress
import com.zenflix.core.model.MangaReaderMode
import com.zenflix.core.model.MangaSavedItem
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.ZenflixFilterPill
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.LocalBottomOverlayPadding
import com.zenflix.core.ui.theme.LocalLiteMode
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTypography
import com.zenflix.core.ui.vm.MangaBrowseUiState
import com.zenflix.core.ui.vm.MangaBrowseViewModel
import com.zenflix.core.ui.vm.MangaDetailUiState
import com.zenflix.core.ui.vm.MangaDetailViewModel
import com.zenflix.core.ui.vm.MangaReaderUiState
import com.zenflix.core.ui.vm.MangaReaderViewModel
import com.zenflix.core.ui.vm.MangaSourceOption
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private fun Map<String, String>.toNetworkHeaders(): NetworkHeaders =
    NetworkHeaders.Builder().apply {
        forEach { (name, value) -> set(name, value) }
    }.build()

@Composable
internal fun MangaCover(
    card: MangaCard,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val coverUrl = card.coverUrl
    val request = remember(coverUrl, card.coverHeaders) {
        if (coverUrl.isNullOrBlank()) null
        else ImageRequest.Builder(context)
            .data(coverUrl)
            .apply {
                if (card.coverHeaders.isNotEmpty()) {
                    httpHeaders(card.coverHeaders.toNetworkHeaders())
                }
            }
            .crossfade(true)
            .build()
    }
    Box(
        modifier = modifier
            .background(ZenflixColors.SurfaceElevated)
            .clip(RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = card.title.ifBlank { "Manga cover" },
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = ZenflixIcons.BookOpen,
                contentDescription = null,
                tint = ZenflixColors.OnSurfaceMuted.copy(alpha = 0.6f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
internal fun MangaPosterCard(
    card: MangaCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(ZenflixColors.SurfaceCard)
        ) {
            MangaCover(card = card, modifier = Modifier.fillMaxSize())
            if (card.rating != null && card.rating!! > 0.0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .zenflixGlass(
                            shape = RoundedCornerShape(7.dp),
                            alpha = 0.68f,
                            borderAlphaTop = 0.22f,
                            borderAlphaBottom = 0.06f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    Icon(
                        imageVector = ZenflixIcons.Star,
                        contentDescription = null,
                        tint = ZenflixColors.Gold,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = " %.1f".format(card.rating),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Text(
            text = card.title,
            color = ZenflixColors.OnSurface,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp)
        )
        val meta = remember(card.key, card.providerLabel, card.latestChapter, card.year) {
            buildList {
                add(card.providerLabel)
                card.latestChapter?.takeIf { it.isNotBlank() }?.let { add(it) }
                    ?: card.year?.let { add(it.toString()) }
            }.joinToString(" · ")
        }
        Text(
            text = meta.ifBlank { " " },
            color = ZenflixColors.OnSurfaceMuted,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MobileMangaHomeScreen(
    vm: MangaBrowseViewModel,
    onOpenManga: (MangaCard) -> Unit,
    onOpenReader: (MangaProgress) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val latestState by rememberUpdatedState(state)
    val bottomClearance = LocalBottomOverlayPadding.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var showSources by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val current = latestState
            if (event == Lifecycle.Event.ON_RESUME &&
                current.error != null &&
                !current.isLoading &&
                current.popular.isEmpty() &&
                current.latest.isEmpty()
            ) {
                vm.load(reset = true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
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
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Read",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.isKidsProfile) {
                        Spacer(Modifier.width(8.dp))
                        BadgePill("KIDS", containerColor = ZenflixColors.Secondary, textColor = Color.Black)
                    }
                }
                val langTag = if (MangaLanguageCatalog.normalize(state.preferredLanguage) != MangaLanguageCatalog.DEFAULT) {
                    " · ${MangaLanguageCatalog.labelOf(state.preferredLanguage)}"
                } else ""
                Text(
                    text = "Manga · Manhwa · Manhua$langTag",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(
                    onClick = { showSources = true },
                    modifier = Modifier.zenflixGlass(shape = CircleShape, alpha = 0.72f)
                ) {
                    Icon(
                        imageVector = ZenflixIcons.Server,
                        contentDescription = "Manga sources",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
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
                            imageVector = ZenflixIcons.Tune,
                            contentDescription = "Manga filters & sort",
                            tint = if (state.filter.isDefault) Color.White else ZenflixColors.Secondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        MangaSearchBar(
            query = state.searchQuery,
            onQueryChange = vm::onSearchQueryChange,
            onSubmit = {
                focusManager.clearFocus()
                vm.submitSearch()
            },
            onClear = vm::clearSearch
        )

        if (state.filter.hasActiveChips) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.filter.format != MangaFormatFilter.ALL) {
                    item(key = "mf_format") {
                        ZenflixFilterPill(
                            label = "${state.filter.format.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(format = MangaFormatFilter.ALL) } }
                        )
                    }
                }
                items(state.filter.genres, key = { "mf_g_$it" }) { genre ->
                    ZenflixFilterPill(
                        label = "$genre ×",
                        selected = true,
                        onClick = { vm.toggleGenre(genre) }
                    )
                }
                if (state.filter.status != MangaStatusFilter.ANY) {
                    item(key = "mf_status") {
                        ZenflixFilterPill(
                            label = "${state.filter.status.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(status = MangaStatusFilter.ANY) } }
                        )
                    }
                }
                if (state.filter.demographic != MangaDemographicFilter.ANY) {
                    item(key = "mf_demo") {
                        ZenflixFilterPill(
                            label = "${state.filter.demographic.label} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(demographic = MangaDemographicFilter.ANY) } }
                        )
                    }
                }
                if (state.filter.minRating != null) {
                    item(key = "mf_rating") {
                        val r = state.filter.minRating!!
                        val rLabel = if (r % 1.0 == 0.0) "${r.toInt()}+ ★ ×" else "$r+ ★ ×"
                        ZenflixFilterPill(
                            label = rLabel,
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(minRating = null) } }
                        )
                    }
                }
                if (state.filter.year != null) {
                    item(key = "mf_year") {
                        ZenflixFilterPill(
                            label = "${state.filter.year} ×",
                            selected = true,
                            onClick = { vm.updateFilter { it.copy(year = null) } }
                        )
                    }
                }
                item(key = "mf_reset") {
                    ZenflixFilterPill(
                        label = "Reset",
                        selected = false,
                        onClick = vm::resetFilters
                    )
                }
            }
        }

        if (state.isFilterOrSearchActive) {
            MangaSearchContent(
                state = state,
                bottomClearance = bottomClearance,
                onOpenManga = onOpenManga,
                onOpenFilters = { showFilterSheet = true },
                onResetFilters = vm::resetFilters,
                onLoadMore = vm::loadMoreDiscover,
                onRetry = vm::submitSearch
            )
        } else {
            MangaBrowseContent(
                state = state,
                bottomClearance = bottomClearance,
                onOpenManga = onOpenManga,
                onOpenReader = onOpenReader,
                onLoadMore = { vm.load(reset = false) },
                onRetry = { vm.load(reset = true) },
                onRemoveProgress = vm::removeFromContinueReading
            )
        }
    }

    if (showSources) {
        MangaSourcesSheet(
            state = state,
            onDismiss = { showSources = false },
            onToggleProvider = vm::toggleProvider,
            onSelectLanguage = vm::setPreferredLanguage
        )
    }

    if (showFilterSheet) {
        MangaFilterModalSheet(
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

@Composable
private fun MangaSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit
) {
    var searchFocused by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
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
            if (query.isEmpty()) {
                Text(
                    text = "Search manga, manhwa, manhua...",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                cursorBrush = SolidColor(ZenflixColors.Secondary),
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { searchFocused = it.isFocused }
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(
                    imageVector = ZenflixIcons.Close,
                    contentDescription = "Clear search",
                    tint = ZenflixColors.OnSurfaceMuted,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun MangaSearchContent(
    state: MangaBrowseUiState,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onOpenManga: (MangaCard) -> Unit,
    onOpenFilters: () -> Unit,
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit
) {
    val query = state.searchQuery.trim()
    val gridState = rememberLazyGridState()
    val shouldLoadMore by remember(state.canLoadMoreDiscover, state.searchResults.size) {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.canLoadMoreDiscover &&
                !state.isSearching &&
                !state.isLoadingMoreDiscover &&
                state.searchResults.isNotEmpty() &&
                lastVisible >= state.searchResults.size - 8
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    when {
        query.length == 1 && state.filter.isDefault && !state.hasSearched -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Type at least 2 characters to search.",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 13.sp
                )
            }
        }
        state.isSearching && state.searchResults.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ZenflixColors.Primary, strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (state.hasActiveQuery) "Searching..." else "Finding matching comics...",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 13.sp
                    )
                }
            }
        }
        state.searchError != null && state.searchResults.isEmpty() -> {
            MangaMessageState(
                message = state.searchError.orEmpty(),
                actionLabel = "Retry",
                onAction = onRetry
            )
        }
        !state.isSearching && state.searchResults.isEmpty() -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = when {
                        state.hasActiveQuery && !state.filter.isDefault ->
                            "No matches for \"$query\" with the active filters."
                        state.hasActiveQuery -> "No results found for \"$query\"."
                        else -> "No comics match the selected filters."
                    },
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onOpenFilters) {
                        Text("Adjust Filters")
                    }
                    if (!state.filter.isDefault) {
                        OutlinedButton(onClick = onResetFilters) {
                            Text("Reset Filters")
                        }
                    }
                }
            }
        }
        else -> {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${state.searchResults.size} ${if (state.searchResults.size == 1) "match" else "matches"}",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp
                    )
                    Text(
                        text = "Sort: ${state.filter.sort.label}",
                        color = ZenflixColors.Secondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable(onClick = onOpenFilters)
                    )
                }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomClearance + 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    gridItems(state.searchResults, key = { it.key }) { card ->
                        MangaPosterCard(
                            card = card,
                            onClick = { onOpenManga(card) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (state.isLoadingMoreDiscover) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(color = ZenflixColors.Primary, strokeWidth = 2.5.dp, modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MangaFilterModalSheet(
    state: MangaBrowseUiState,
    onDismiss: () -> Unit,
    onUpdateFilter: ((MangaSearchFilter) -> MangaSearchFilter) -> Unit,
    onToggleGenre: (String) -> Unit,
    onReset: () -> Unit
) {
    var showAllGenres by remember { mutableStateOf(false) }
    val genreChoices = remember(state.filter.genres, state.allowAdult, state.isKidsProfile, showAllGenres) {
        val adultPrefix = if (state.allowAdult && !state.isKidsProfile) ADULT_MANGA_GENRES else emptyList()
        val allOptions = (adultPrefix + MANGA_GENRE_OPTIONS).distinctBy { it.trim().lowercase() }
        if (showAllGenres) allOptions else {
            val priorityFirst = (state.filter.genres + adultPrefix).distinctBy { it.trim().lowercase() }
            val rest = allOptions.filterNot { g -> priorityFirst.any { it.equals(g, ignoreCase = true) } }
            (priorityFirst + rest).take(16)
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
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Manga & Comic Filters", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (state.filter.isDefault) {
                            "Combine format, multiple genres, status & more"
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
                Text("Format", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MangaFormatFilter.entries.forEach { fmt ->
                        ZenflixFilterPill(
                            label = fmt.label,
                            selected = state.filter.format == fmt,
                            onClick = { onUpdateFilter { it.copy(format = fmt) } }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Genres (Combine Multiple)",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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
                        Text(
                            text = if (showAllGenres) "Less" else "Show all",
                            color = ZenflixColors.Secondary,
                            fontSize = 12.sp,
                            modifier = Modifier.clickable { showAllGenres = !showAllGenres }
                        )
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

                Text("Sort By", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MangaSort.entries) { sortOpt ->
                        ZenflixFilterPill(
                            label = sortOpt.label,
                            selected = state.filter.sort == sortOpt,
                            onClick = { onUpdateFilter { it.copy(sort = sortOpt) } }
                        )
                    }
                }

                Text("Publication Status", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MangaStatusFilter.entries) { st ->
                        ZenflixFilterPill(
                            label = st.label,
                            selected = state.filter.status == st,
                            onClick = { onUpdateFilter { it.copy(status = st) } }
                        )
                    }
                }

                Text("Demographic", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(MangaDemographicFilter.entries) { demo ->
                        ZenflixFilterPill(
                            label = demo.label,
                            selected = state.filter.demographic == demo,
                            onClick = { onUpdateFilter { it.copy(demographic = demo) } }
                        )
                    }
                }

                Text("Minimum Rating", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(null to "Any", 7.0 to "7+", 8.0 to "8+", 8.5 to "8.5+")) { (valRating, label) ->
                        ZenflixFilterPill(
                            label = label,
                            selected = state.filter.minRating == valRating,
                            onClick = { onUpdateFilter { it.copy(minRating = valRating) } }
                        )
                    }
                }

                Text("Release Year", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        ZenflixFilterPill(
                            label = "Any Year",
                            selected = state.filter.year == null,
                            onClick = { onUpdateFilter { it.copy(year = null) } }
                        )
                    }
                    items(MANGA_EXACT_YEARS) { yr ->
                        ZenflixFilterPill(
                            label = yr.toString(),
                            selected = state.filter.year == yr,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(year = if (it.year == yr) null else yr)
                                }
                            }
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))
            }

            val buttonLabel = when {
                state.isSearching -> "Loading Results..."
                state.isFilterOrSearchActive && state.searchResults.isNotEmpty() ->
                    "Show ${state.searchResults.size} Results"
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
private fun MangaBrowseContent(
    state: MangaBrowseUiState,
    bottomClearance: androidx.compose.ui.unit.Dp,
    onOpenManga: (MangaCard) -> Unit,
    onOpenReader: (MangaProgress) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onRemoveProgress: (String) -> Unit
) {
    when {
        state.isLoading && state.popular.isEmpty() && state.latest.isEmpty() -> {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = ZenflixColors.Primary, strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Gathering manga from sources…",
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 13.sp
                    )
                }
            }
        }
        state.error != null && state.popular.isEmpty() && state.latest.isEmpty() -> {
            MangaMessageState(
                message = state.error ?: "Could not load manga",
                actionLabel = "Retry",
                onAction = onRetry
            )
        }
        else -> {
            val latestRows = remember(state.latest) { state.latest.chunked(3) }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = bottomClearance + 24.dp)
            ) {
                if (state.continueReading.isNotEmpty()) {
                    item(key = "continue_reading") {
                        ContinueReadingSection(
                            items = state.continueReading,
                            onOpen = onOpenReader,
                            onRemove = onRemoveProgress,
                            modifier = Modifier.padding(bottom = 18.dp)
                        )
                    }
                }
                if (state.saved.isNotEmpty()) {
                    item(key = "saved") {
                        SavedSection(
                            items = state.saved,
                            onOpen = onOpenManga,
                            modifier = Modifier.padding(bottom = 18.dp)
                        )
                    }
                }
                if (state.popular.isNotEmpty()) {
                    item(key = "popular_now") {
                        Column(
                            modifier = Modifier.padding(bottom = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SectionHeader(
                                title = "Popular Now",
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            PopularRail(items = state.popular, onOpen = onOpenManga)
                        }
                    }
                }
                if (latestRows.isNotEmpty()) {
                    item(key = "latest_header") {
                        SectionHeader(
                            title = "Latest Updates",
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                        )
                    }
                    itemsIndexed(
                        latestRows,
                        key = { index, row -> "latest_row_${index}_${row.firstOrNull()?.key ?: ""}" }
                    ) { rowIndex, rowCards ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    bottom = if (rowIndex == latestRows.lastIndex) 0.dp else 14.dp
                                ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowCards.forEach { card ->
                                MangaPosterCard(
                                    card = card,
                                    onClick = { onOpenManga(card) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowCards.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                    if (state.canLoadMore) {
                        item(key = "load_more") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                OutlinedButton(
                                    onClick = onLoadMore,
                                    enabled = !state.isLoadingMore,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ZenflixColors.OnSurface)
                                ) {
                                    if (state.isLoadingMore) {
                                        CircularProgressIndicator(
                                            color = ZenflixColors.OnSurface,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("Loading…")
                                    } else {
                                        Text("Load More")
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.popular.isEmpty() && state.latest.isEmpty() && state.error != null) {
                    item(key = "partial_error") {
                        Text(
                            text = state.error.orEmpty(),
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = ZenflixTypography.RailTitle
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                color = ZenflixColors.OnSurfaceMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

@Composable
private fun PopularRail(
    items: List<MangaCard>,
    onOpen: (MangaCard) -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        this.items(items, key = { it.key }) { card ->
            MangaPosterCard(
                card = card,
                onClick = { onOpen(card) },
                modifier = Modifier.width(128.dp)
            )
        }
    }
}

@Composable
private fun ContinueReadingSection(
    items: List<MangaProgress>,
    onOpen: (MangaProgress) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(
            title = "Continue Reading",
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            this.items(items, key = { it.mangaKey }) { progress ->
                Row(
                    modifier = Modifier
                        .width(256.dp)
                        .zenflixGlass(
                            shape = RoundedCornerShape(12.dp),
                            alpha = 0.78f,
                            borderAlphaTop = 0.18f,
                            borderAlphaBottom = 0.05f,
                            baseColor = ZenflixColors.SurfaceCard
                        )
                        .clickable { onOpen(progress) }
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MangaCover(
                        card = progress.manga,
                        modifier = Modifier
                            .width(52.dp)
                            .height(74.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = progress.manga.title,
                            color = ZenflixColors.OnSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = progress.chapterTitle,
                            color = ZenflixColors.Secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = ZenflixColors.Primary,
                            trackColor = Color.White.copy(alpha = 0.22f)
                        )
                        Text(
                            text = if (progress.pageCount > 0) {
                                "${(progress.progressFraction * 100).roundToInt()}% · ${progress.manga.providerLabel}"
                            } else {
                                progress.manga.providerLabel
                            },
                            color = ZenflixColors.OnSurfaceMuted,
                            fontSize = 10.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = { onRemove(progress.mangaKey) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = ZenflixIcons.Close,
                            contentDescription = "Remove from continue reading",
                            tint = ZenflixColors.OnSurfaceMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSection(
    items: List<MangaSavedItem>,
    onOpen: (MangaCard) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SectionHeader(
            title = "Saved",
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            this.items(items, key = { it.mangaKey }) { saved ->
                MangaPosterCard(
                    card = saved.manga,
                    onClick = { onOpen(saved.manga) },
                    modifier = Modifier.width(128.dp)
                )
            }
        }
    }
}

@Composable
private fun MangaMessageState(
    message: String,
    actionLabel: String,
    onAction: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = ZenflixIcons.BookOpen,
                contentDescription = null,
                tint = ZenflixColors.OnSurfaceMuted,
                modifier = Modifier.size(40.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                color = ZenflixColors.OnSurface,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(
                onClick = onAction,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = ZenflixColors.OnSurface)
            ) {
                Text(actionLabel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MangaSourcesSheet(
    state: MangaBrowseUiState,
    onDismiss: () -> Unit,
    onToggleProvider: (String) -> Unit,
    onSelectLanguage: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = ZenflixColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "Reading Language",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Applies to multi-language sources (MangaDex, Comix). Other sources are English-only.",
                color = ZenflixColors.OnSurfaceMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(MangaLanguageCatalog.options, key = { it.code }) { opt ->
                    ZenflixFilterPill(
                        label = opt.label,
                        selected = MangaLanguageCatalog.normalize(state.preferredLanguage) == opt.code,
                        onClick = { onSelectLanguage(opt.code) }
                    )
                }
            }
            HorizontalDivider(color = ZenflixColors.Divider, modifier = Modifier.padding(vertical = 12.dp))
            Text(
                text = "Manga Sources",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Search, popular, and latest results are aggregated from enabled sources.",
                color = ZenflixColors.OnSurfaceMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
            )
            state.providers.forEachIndexed { index, option ->
                MangaSourceRow(option = option, onToggle = { onToggleProvider(option.descriptor.id) })
                if (index < state.providers.lastIndex) {
                    HorizontalDivider(color = ZenflixColors.Divider)
                }
            }
            if (state.providers.count { it.enabled } == 0) {
                Text(
                    text = "All sources are disabled. Enable at least one source to browse.",
                    color = ZenflixColors.Gold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun MangaSourceRow(
    option: MangaSourceOption,
    onToggle: () -> Unit
) {
    val descriptor = option.descriptor
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = descriptor.label,
                color = ZenflixColors.OnSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            val formats = descriptor.formats.joinToString(" · ") { it.label }
            Text(
                text = "${descriptor.language} · $formats",
                color = ZenflixColors.OnSurfaceMuted,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
        Switch(checked = option.enabled, onCheckedChange = { onToggle() })
    }
}

@Composable
fun MobileMangaDetailScreen(
    vm: MangaDetailViewModel,
    onBack: () -> Unit,
    onReadChapter: (chapterSourceId: String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background)
    ) {
        when {
            state.isLoading && state.detail == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ZenflixColors.Primary, strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(12.dp))
                        Text("Loading details...", color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp)
                    }
                }
                MangaFloatingBackButton(
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                )
            }
            state.error != null && state.detail == null -> {
                MangaMessageState(
                    message = state.error ?: "Could not load manga",
                    actionLabel = "Retry",
                    onAction = vm::retry
                )
                MangaFloatingBackButton(
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                )
            }
            state.detail != null -> {
                MangaDetailContent(
                    state = state,
                    detail = state.detail!!,
                    onBack = onBack,
                    onReadChapter = onReadChapter,
                    onToggleSaved = vm::toggleSaved,
                    onClearProgress = vm::clearProgress,
                    onSelectLanguage = vm::selectLanguage
                )
            }
        }
    }
}

@Composable
private fun MangaFloatingBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onBack,
        modifier = modifier.zenflixGlass(
            shape = CircleShape,
            alpha = 0.62f,
            borderAlphaTop = 0.26f,
            baseColor = Color(0xFF0A0F1A)
        )
    ) {
        Icon(
            imageVector = ZenflixIcons.ArrowBack,
            contentDescription = "Back",
            tint = Color.White
        )
    }
}

@Composable
private fun MangaDetailContent(
    state: MangaDetailUiState,
    detail: MangaDetail,
    onBack: () -> Unit,
    onReadChapter: (String) -> Unit,
    onToggleSaved: () -> Unit,
    onClearProgress: () -> Unit,
    onSelectLanguage: (String) -> Unit
) {
    var expanded by rememberSaveable(detail.card.key) { mutableStateOf(false) }
    var newestFirst by rememberSaveable { mutableStateOf(true) }
    val orderedChapters = remember(detail.chapters, newestFirst) {
        if (newestFirst) detail.chapters.asReversed() else detail.chapters
    }
    val continueChapter = detail.chapters.firstOrNull { it.sourceId == state.progress?.chapterId }
    val primaryChapter = continueChapter ?: detail.chapters.firstOrNull()
    val primaryLabel = when {
        continueChapter != null -> "Continue ${continueChapter.title}"
        detail.chapters.isNotEmpty() -> "Start Reading"
        else -> "No Chapters"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp)
    ) {
        item(key = "hero") {
            Box(modifier = Modifier.fillMaxWidth()) {
                if (!detail.card.coverUrl.isNullOrBlank()) {
                    MangaCover(
                        card = detail.card,
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(0.dp))
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.45f),
                                0.35f to ZenflixColors.Background.copy(alpha = 0.78f),
                                1f to ZenflixColors.Background
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 64.dp, start = 16.dp, end = 16.dp, bottom = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        MangaCover(
                            card = detail.card,
                            modifier = Modifier
                                .width(108.dp)
                                .height(158.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = detail.card.title,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                            val metaItems = buildList {
                                detail.format.takeIf { it != MangaFormat.UNKNOWN }?.let { add(it.label) }
                                detail.status?.takeIf { it.isNotBlank() }?.let { add(it.replaceFirstChar { c -> c.uppercase() }) }
                                detail.year?.let { add(it.toString()) }
                            }.joinToString(" · ")
                            Row(
                                modifier = Modifier.padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (metaItems.isNotBlank()) {
                                    Text(
                                        text = metaItems,
                                        color = ZenflixColors.OnSurfaceMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                detail.rating?.takeIf { it > 0.0 }?.let { rating ->
                                    BadgePill(
                                        text = "★ %.1f".format(rating),
                                        textColor = ZenflixColors.Gold
                                    )
                                }
                            }
                            detail.author?.takeIf { it.isNotBlank() }?.let { author ->
                                Text(
                                    text = author,
                                    color = ZenflixColors.OnSurfaceMuted,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            BadgePill(
                                text = "${detail.card.providerLabel} · ${detail.chapters.size} chapters",
                                containerColor = ZenflixColors.SurfaceElevated,
                                textColor = ZenflixColors.OnSurfaceMuted
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { primaryChapter?.let { onReadChapter(it.sourceId) } },
                            enabled = primaryChapter != null,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ZenflixColors.Primary,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(
                                imageVector = ZenflixIcons.Play,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = primaryLabel,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = onToggleSaved,
                            modifier = Modifier.zenflixGlass(
                                shape = CircleShape,
                                alpha = 0.80f,
                                baseColor = ZenflixColors.SurfaceElevated
                            )
                        ) {
                            Icon(
                                imageVector = if (state.isSaved) ZenflixIcons.HeartFill else ZenflixIcons.Heart,
                                contentDescription = if (state.isSaved) "Remove from saved" else "Save manga",
                                tint = if (state.isSaved) ZenflixColors.Primary else Color.White
                            )
                        }
                    }
                }
                MangaFloatingBackButton(
                    onBack = onBack,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                )
            }
        }

        item(key = "details_body") {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                if (detail.genres.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        detail.genres.take(12).forEach { genre ->
                            ZenflixFilterPill(
                                label = genre,
                                selected = false,
                                onClick = {}
                            )
                        }
                    }
                }

                state.progress?.let { progress ->
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Reading ${progress.chapterTitle}" +
                                    if (progress.pageCount > 0) {
                                        " · ${(progress.progressFraction * 100).roundToInt()}%"
                                    } else "",
                                color = ZenflixColors.OnSurfaceMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onClearProgress) {
                                Text("Clear", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                            }
                        }
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = ZenflixColors.Primary,
                            trackColor = ZenflixColors.SurfaceElevated
                        )
                    }
                }

                if (detail.description.isNotBlank()) {
                    Column(modifier = Modifier.padding(top = 14.dp)) {
                        Text(
                            text = "Synopsis",
                            style = ZenflixTypography.RailTitle
                        )
                        Text(
                            text = detail.description,
                            color = ZenflixColors.OnSurface,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = if (expanded) Int.MAX_VALUE else 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        if (detail.description.length > 220) {
                            TextButton(
                                onClick = { expanded = !expanded },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(
                                    text = if (expanded) "Show less" else "Read more",
                                    color = ZenflixColors.Secondary,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }

                Column(modifier = Modifier.padding(top = 14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Language",
                            style = ZenflixTypography.RailTitle
                        )
                        if (state.availableLanguages.size <= 1) {
                            Text(
                                text = "Only ${MangaLanguageCatalog.labelOf(state.availableLanguages.firstOrNull() ?: MangaLanguageCatalog.DEFAULT)} from ${detail.card.providerLabel}",
                                color = ZenflixColors.OnSurfaceMuted,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (state.availableLanguages.size > 1) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            item(key = "lang_all") {
                                ZenflixFilterPill(
                                    label = "All",
                                    selected = MangaLanguageCatalog.isAll(state.selectedLanguage),
                                    onClick = { onSelectLanguage(MangaLanguageCatalog.ALL) }
                                )
                            }
                            items(state.availableLanguages, key = { "lang_$it" }) { langCode ->
                                ZenflixFilterPill(
                                    label = MangaLanguageCatalog.labelOf(langCode),
                                    selected = state.selectedLanguage.equals(langCode, ignoreCase = true),
                                    onClick = { onSelectLanguage(langCode) }
                                )
                            }
                        }
                    } else {
                        val singleCode = state.availableLanguages.firstOrNull() ?: MangaLanguageCatalog.DEFAULT
                        ZenflixFilterPill(
                            label = MangaLanguageCatalog.labelOf(singleCode),
                            selected = true,
                            onClick = {}
                        )
                    }
                    state.languageNotice?.let { notice ->
                        Text(
                            text = notice,
                            color = ZenflixColors.Gold,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Chapters (${detail.chapters.size})",
                            style = ZenflixTypography.RailTitle
                        )
                        if (state.isChaptersLoading) {
                            CircularProgressIndicator(
                                color = ZenflixColors.Secondary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    TextButton(onClick = { newestFirst = !newestFirst }) {
                        Text(
                            text = if (newestFirst) "Newest first" else "Oldest first",
                            color = ZenflixColors.Secondary,
                            fontSize = 12.sp
                        )
                    }
                }
            }
        }

        if (detail.chapters.isEmpty()) {
            item(key = "no_chapters") {
                Text(
                    text = state.languageNotice ?: "No chapters available from this source.",
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        } else {
            val showLangTags = MangaLanguageCatalog.isAll(state.selectedLanguage) ||
                state.availableLanguages.any { !it.equals(MangaLanguageCatalog.DEFAULT, ignoreCase = true) }
            items(orderedChapters, key = { it.key }) { chapter ->
                MangaChapterRow(
                    chapter = chapter,
                    progress = state.progress?.takeIf { it.chapterId == chapter.sourceId },
                    providerLabel = detail.card.providerLabel,
                    showLanguageTag = showLangTags,
                    onClick = { onReadChapter(chapter.sourceId) }
                )
            }
        }
    }
}

@Composable
private fun MangaChapterRow(
    chapter: MangaChapter,
    progress: MangaProgress?,
    providerLabel: String,
    showLanguageTag: Boolean,
    onClick: () -> Unit
) {
    val current = progress != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = chapter.title,
                color = if (current) ZenflixColors.Primary else ZenflixColors.OnSurface,
                fontSize = 14.sp,
                fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val meta = buildList {
                if (showLanguageTag) {
                    add(MangaLanguageCatalog.shortCode(chapter.language))
                }
                chapter.scanlationGroup?.takeIf { it.isNotBlank() }?.let { add(it) }
                chapter.pageCount?.takeIf { it > 0 }?.let { add("$it pages") }
                formatChapterDate(chapter.publishedAt)?.let { add(it) }
                if (current && progress != null && progress.pageCount > 0) {
                    add("${(progress.progressFraction * 100).roundToInt()}%")
                } else if (!current) {
                    add(providerLabel)
                }
            }.joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    color = ZenflixColors.OnSurfaceMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Icon(
            imageVector = ZenflixIcons.CaretRight,
            contentDescription = "Read ${chapter.title}",
            tint = ZenflixColors.OnSurfaceMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun formatChapterDate(epochMs: Long?): String? {
    if (epochMs == null || epochMs <= 0L) return null
    return runCatching {
        SimpleDateFormat("MMM d, yyyy", Locale.US).format(Date(epochMs))
    }.getOrNull()
}

@Composable
fun MobileMangaReaderScreen(
    vm: MangaReaderViewModel,
    onBack: () -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    var showControls by remember { mutableStateOf(true) }
    val primaryContent: (@Composable () -> Unit) = {
        when {
            state.error != null && state.pages.isEmpty() -> {
                ReaderErrorState(
                    message = state.error ?: "Could not load chapter",
                    onRetry = vm::retry,
                    onBack = onBack
                )
            }
            state.isLoading && state.pages.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Loading ${state.chapter?.title ?: "chapter"}…",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 13.sp
                        )
                    }
                }
            }
            state.pages.isNotEmpty() -> {
                key(state.chapter?.key, state.pages.size) {
                    if (state.resolvedMode == MangaReaderMode.VERTICAL) {
                        VerticalMangaReader(
                            state = state,
                            onPageChanged = vm::onPageChanged,
                            onPrevChapter = { vm.openAdjacent(-1) },
                            onNextChapter = { vm.openAdjacent(1) }
                        )
                    } else {
                        PagedMangaReader(
                            state = state,
                            onPageChanged = vm::onPageChanged,
                            onToggleControls = { showControls = !showControls }
                        )
                    }
                }
            }
            else -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Nothing to read", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .let { base ->
                if (state.resolvedMode == MangaReaderMode.VERTICAL || state.pages.isEmpty()) {
                    base.pointerInput(Unit) {
                        detectTapGestures(onTap = { showControls = !showControls })
                    }
                } else {
                    base
                }
            }
    ) {
        primaryContent()

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.82f),
                                    Color.Black.copy(alpha = 0.35f),
                                    Color.Transparent
                                )
                            )
                        )
                        .padding(start = 4.dp, end = 12.dp, top = 6.dp, bottom = 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = ZenflixIcons.ArrowBack,
                            contentDescription = "Back",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.detail?.card?.title ?: "Manga",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.chapter?.title ?: "",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (state.chapterCount > 0 && state.chapterIndex >= 0) {
                        Text(
                            text = "${state.chapterIndex + 1} / ${state.chapterCount}",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 12.sp
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.9f)
                                )
                            )
                        )
                        .padding(top = 34.dp, bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (state.resolvedMode == MangaReaderMode.PAGED && state.pages.isNotEmpty()) {
                        Text(
                            text = "Page ${(state.initialPage + 1).coerceAtMost(state.pages.size)} / ${state.pages.size}" +
                                if (state.pagedRtl) " · RTL" else "",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    } else if (state.resolvedMode == MangaReaderMode.VERTICAL && state.pages.isNotEmpty()) {
                        val fraction = ((state.initialPage + 1f) / state.pages.size).coerceIn(0f, 1f)
                        Text(
                            text = "Page ${(state.initialPage + 1).coerceAtMost(state.pages.size)} / ${state.pages.size} · ${(fraction * 100).roundToInt()}%",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderControlButton(
                            icon = ZenflixIcons.CaretLeft,
                            label = "Prev Ch.",
                            enabled = state.hasPrev && !state.isLoading,
                            onClick = { vm.openAdjacent(-1) }
                        )
                        ReaderControlButton(
                            icon = ZenflixIcons.BookOpen,
                            label = if (state.resolvedMode == MangaReaderMode.VERTICAL) "Webtoon" else "Paged",
                            enabled = state.pages.isNotEmpty(),
                            active = state.resolvedMode == MangaReaderMode.VERTICAL,
                            onClick = vm::toggleReaderMode
                        )
                        if (state.resolvedMode == MangaReaderMode.PAGED) {
                            ReaderTextControl(
                                value = if (state.pagedRtl) "RTL" else "LTR",
                                label = "Direction",
                                active = state.pagedRtl,
                                onClick = vm::togglePagedRtl
                            )
                        }
                        ReaderControlButton(
                            icon = ZenflixIcons.CaretRight,
                            label = "Next Ch.",
                            enabled = state.hasNext && !state.isLoading,
                            onClick = { vm.openAdjacent(1) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VerticalMangaReader(
    state: MangaReaderUiState,
    onPageChanged: (Int, Int) -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit
) {
    val lastIndex = state.pages.lastIndex
    val startIndex = state.initialPage.coerceIn(0, lastIndex.coerceAtLeast(0))
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = startIndex,
        initialFirstVisibleItemScrollOffset = state.initialScrollOffset.coerceAtLeast(0)
    )
    ReaderPrefetchEffect(
        chapterKey = state.chapter?.key,
        pages = state.pages,
        currentPage = listState.firstVisibleItemIndex,
        vertical = true
    )
    androidx.compose.runtime.LaunchedEffect(listState, state.chapter?.key) {
        snapshotFlowOf(listState)
            .distinctUntilChanged()
            .collectLatest { (index, offset) ->
                kotlinx.coroutines.delay(180)
                onPageChanged(index, offset)
            }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        itemsIndexed(
            items = state.pages,
            key = { index, page -> "$index:${page.url}" }
        ) { index, page ->
            MangaPageImage(
                page = page,
                pageNumber = index + 1,
                modifier = Modifier.fillMaxWidth(),
                contentScale = ContentScale.FillWidth
            )
        }
        item(key = "chapter_footer") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "End of ${state.chapter?.title ?: "chapter"}",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = onPrevChapter,
                        enabled = state.hasPrev,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                    ) {
                        Icon(
                            imageVector = ZenflixIcons.CaretLeft,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Previous Chapter")
                    }
                    Button(
                        onClick = onNextChapter,
                        enabled = state.hasNext,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ZenflixColors.Primary,
                            contentColor = Color.White
                        )
                    ) {
                        Text("Next Chapter")
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = ZenflixIcons.CaretRight,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun snapshotFlowOf(listState: androidx.compose.foundation.lazy.LazyListState) =
    androidx.compose.runtime.snapshotFlow {
        listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
    }

@Composable
private fun PagedMangaReader(
    state: MangaReaderUiState,
    onPageChanged: (Int, Int) -> Unit,
    onToggleControls: () -> Unit
) {
    val lastIndex = state.pages.lastIndex
    val startPage = state.initialPage.coerceIn(0, lastIndex.coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = startPage,
        pageCount = { state.pages.size }
    )
    val scope = rememberCoroutineScope()
    ReaderPrefetchEffect(
        chapterKey = state.chapter?.key,
        pages = state.pages,
        currentPage = pagerState.currentPage,
        vertical = false
    )
    androidx.compose.runtime.LaunchedEffect(pagerState, state.chapter?.key) {
        androidx.compose.runtime.snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page -> onPageChanged(page, 0) }
    }
    HorizontalPager(
        state = pagerState,
        beyondViewportPageCount = 1,
        reverseLayout = state.pagedRtl,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(state.pagedRtl, state.pages.size) {
                detectTapGestures { offset ->
                    val fraction = if (size.width > 0) offset.x / size.width.toFloat() else 0.5f
                    val step = when {
                        fraction < 0.24f -> if (state.pagedRtl) 1 else -1
                        fraction > 0.76f -> if (state.pagedRtl) -1 else 1
                        else -> 0
                    }
                    if (step == 0) {
                        onToggleControls()
                    } else {
                        val target = (pagerState.currentPage + step).coerceIn(0, state.pages.lastIndex)
                        if (target != pagerState.currentPage) {
                            scope.launch { pagerState.animateScrollToPage(target) }
                        }
                    }
                }
            }
    ) { pageIndex ->
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            MangaPageImage(
                page = state.pages[pageIndex],
                pageNumber = pageIndex + 1,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        }
    }
}

@Composable
private fun rememberReaderTargetSizes(): Pair<Int, Int> {
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val liteMode = LocalLiteMode.current
    val widthPx = remember(configuration.screenWidthDp, density.density) {
        with(density) { configuration.screenWidthDp.dp.roundToPx() }.coerceIn(720, 1600)
    }
    val maxHeightPx = if (liteMode) 4096 else 8192
    return widthPx to maxHeightPx
}

private fun buildMangaPageRequest(
    context: android.content.Context,
    url: String,
    headers: Map<String, String>,
    targetWidthPx: Int,
    maxBitmapHeightPx: Int,
    vertical: Boolean,
    bypassCache: Boolean = false
): ImageRequest = ImageRequest.Builder(context)
    .data(url)
    .apply {
        if (headers.isNotEmpty()) {
            httpHeaders(headers.toNetworkHeaders())
        }
        if (bypassCache) {
            memoryCachePolicy(CachePolicy.WRITE_ONLY)
            diskCachePolicy(CachePolicy.WRITE_ONLY)
        }
        if (vertical) {
            size(Size(targetWidthPx, Dimension.Undefined))
        } else {
            size(Size(targetWidthPx, (maxBitmapHeightPx / 2).coerceAtLeast(2048)))
        }
    }
    .maxBitmapSize(Size(targetWidthPx, maxBitmapHeightPx))
    .allowHardware(false)
    .crossfade(false)
    .build()

@Composable
private fun ReaderPrefetchEffect(
    chapterKey: String?,
    pages: List<MangaPage>,
    currentPage: Int,
    vertical: Boolean
) {
    if (pages.isEmpty()) return
    val context = LocalContext.current
    val liteMode = LocalLiteMode.current
    val (targetWidthPx, maxBitmapHeightPx) = rememberReaderTargetSizes()
    val prefetchAhead = if (liteMode) 2 else 3
    val inFlight = remember(chapterKey) { mutableListOf<Disposable>() }
    val enqueuedKeys = remember(chapterKey, vertical, targetWidthPx) { HashSet<Int>() }

    DisposableEffect(chapterKey) {
        onDispose {
            inFlight.forEach { it.dispose() }
            inFlight.clear()
        }
    }

    LaunchedEffect(chapterKey, currentPage, pages.size, vertical, targetWidthPx, maxBitmapHeightPx) {
        // Brief settle delay prevents wasting bandwidth/CPU during fast fling scrolling.
        kotlinx.coroutines.delay(110)
        inFlight.removeAll { it.isDisposed }
        val imageLoader = SingletonImageLoader.get(context)
        val start = (currentPage + 1).coerceAtLeast(0)
        val end = (currentPage + prefetchAhead).coerceAtMost(pages.lastIndex)
        for (i in start..end) {
            if (!enqueuedKeys.add(i)) continue
            val page = pages[i]
            val request = buildMangaPageRequest(
                context = context,
                url = page.url,
                headers = page.headers,
                targetWidthPx = targetWidthPx,
                maxBitmapHeightPx = maxBitmapHeightPx,
                vertical = vertical
            )
            inFlight += imageLoader.enqueue(request)
        }
    }
}

@Composable
private fun MangaPageImage(
    page: MangaPage,
    pageNumber: Int,
    modifier: Modifier = Modifier,
    contentScale: ContentScale
) {
    val context = LocalContext.current
    val (targetWidthPx, maxBitmapHeightPx) = rememberReaderTargetSizes()
    val candidates = remember(page.url, page.fallbackUrls) {
        (listOf(page.url) + page.fallbackUrls).distinct()
    }
    var urlAttempt by remember(page.url, page.fallbackUrls) { mutableIntStateOf(0) }
    var retryNonce by remember(page.url, page.fallbackUrls) { mutableIntStateOf(0) }
    val activeUrl = candidates.getOrElse(urlAttempt) { page.url }

    val request = remember(activeUrl, page.headers, retryNonce, contentScale, targetWidthPx, maxBitmapHeightPx) {
        buildMangaPageRequest(
            context = context,
            url = activeUrl,
            headers = page.headers,
            targetWidthPx = targetWidthPx,
            maxBitmapHeightPx = maxBitmapHeightPx,
            vertical = contentScale == ContentScale.FillWidth,
            bypassCache = retryNonce > 0
        )
    }
    val painter = rememberAsyncImagePainter(model = request)
    val painterState by painter.state.collectAsStateWithLifecycle()

    LaunchedEffect(painterState, urlAttempt, candidates.size) {
        if (painterState is AsyncImagePainter.State.Error && urlAttempt + 1 < candidates.size) {
            urlAttempt += 1
        }
    }

    val width = page.width
    val height = page.height
    val ratio = if (width != null && height != null && width > 0 && height > 0) {
        width.toFloat() / height.toFloat()
    } else null
    val sizedModifier = when {
        ratio != null && contentScale == ContentScale.FillWidth -> modifier.aspectRatio(ratio)
        contentScale == ContentScale.FillWidth && painterState !is AsyncImagePainter.State.Success ->
            modifier.defaultMinSize(minHeight = 360.dp)
        else -> modifier
    }
    val hasNextFallback = urlAttempt + 1 < candidates.size
    val showLoading = painterState is AsyncImagePainter.State.Loading ||
        painterState is AsyncImagePainter.State.Empty ||
        (painterState is AsyncImagePainter.State.Error && hasNextFallback)
    val showError = painterState is AsyncImagePainter.State.Error && !hasNextFallback

    Box(
        modifier = sizedModifier.background(
            if (painterState is AsyncImagePainter.State.Success) Color.Black else Color(0xFF0E1016)
        ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painter,
            contentDescription = "Page $pageNumber",
            contentScale = contentScale,
            modifier = if (contentScale == ContentScale.FillWidth) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
        )
        if (showLoading) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                CircularProgressIndicator(
                    color = Color.White.copy(alpha = 0.72f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Page $pageNumber",
                    color = Color.White.copy(alpha = 0.55f),
                    fontSize = 11.sp
                )
            }
        } else if (showError) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(20.dp)
            ) {
                Text(
                    text = "Could not load page $pageNumber",
                    color = Color.White.copy(alpha = 0.8f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        urlAttempt = 0
                        retryNonce++
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Text("Retry")
                }
            }
        }
    }
}

@Composable
private fun ReaderControlButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    active: Boolean = false
) {
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.32f)
        active -> ZenflixColors.Secondary
        else -> Color.White
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (enabled) Color.White.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.32f),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ReaderTextControl(
    value: String,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = if (active) ZenflixColors.Secondary else Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = Color.White.copy(alpha = 0.9f),
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ReaderErrorState(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = ZenflixIcons.BookOpen,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(42.dp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = message,
                color = Color.White,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = onBack,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) {
                    Text("Back")
                }
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ZenflixColors.Primary,
                        contentColor = Color.White
                    )
                ) {
                    Text("Retry")
                }
            }
        }
    }
}
