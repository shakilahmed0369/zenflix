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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.PlayerSettingsPrefs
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
import com.zenflix.core.ui.vm.SEARCH_COUNTRY_OPTIONS
import com.zenflix.core.ui.vm.SEARCH_DISCOVERY_PRESETS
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
import com.zenflix.core.ui.vm.TonightUiState
import com.zenflix.core.ui.vm.TonightViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TvHomeScreen(
    vm: HomeViewModel,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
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
    TvHomeContent(
        state = state,
        onRetry = { vm.loadHome() },
        onOpenTitle = onOpenTitle,
        onPlayTitle = onPlayTitle,
        moveDownToContentNonce = moveDownToContentNonce,
        onMoveUpToTopBar = onMoveUpToTopBar
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvHomeContent(
    state: HomeUiState,
    onRetry: () -> Unit,
    onOpenTitle: (String) -> Unit,
    onPlayTitle: (String, Int?, Int?) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val isLite = LocalLiteMode.current
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val density = LocalDensity.current
    val topPaddingPx = with(density) { topBarClearance.toPx() }
    val bottomPaddingPx = with(density) { 24.dp.toPx() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    if (state.isLoading && state.rails.isEmpty()) {
        TvHomeSkeleton(metrics = metrics)
        return
    }

    if (state.error != null && state.rails.isEmpty() && state.heroItems.isEmpty()) {
        val retryFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { runCatching { retryFocus.requestFocus() } }
        LaunchedEffect(moveDownToContentNonce) {
            if (moveDownToContentNonce > 0) runCatching { retryFocus.requestFocus() }
        }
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
                    modifier = Modifier
                        .focusRequester(retryFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                            ) {
                                onMoveUpToTopBar()
                                true
                            } else {
                                false
                            }
                        }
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
    val hasCw = state.continueWatching.isNotEmpty()
    val allRails = remember(state.personalRails, state.rails) { state.personalRails + state.rails }
    val sectionCount = (if (hasCw) 1 else 0) + allRails.size
    val sectionFirstFocusRequesters = remember(sectionCount) { List(sectionCount) { FocusRequester() } }
    val heroLazyOffset = if (hero != null) 1 else 0

    LaunchedEffect(hero != null) {
        if (hero != null && listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
            withFrameNanos {}
            runCatching { heroPlayFocus.requestFocus() }
        }
    }

    LaunchedEffect(state.heroItems.size, listState.firstVisibleItemIndex) {
        if (state.heroItems.size > 1 && listState.firstVisibleItemIndex == 0) {
            while (true) {
                delay(5_000L)
                heroIdx = (heroIdx + 1) % state.heroItems.size
            }
        }
    }

    LaunchedEffect(moveDownToContentNonce) {
        if (moveDownToContentNonce > 0) {
            if (hero != null) {
                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                    listState.animateScrollToItem(0)
                }
                withFrameNanos {}
                runCatching { heroPlayFocus.requestFocus() }
            } else {
                sectionFirstFocusRequesters.firstOrNull()?.let { runCatching { it.requestFocus() } }
            }
        }
    }

    val heroUpModifier = Modifier.onPreviewKeyEvent { ev ->
        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
        ) {
            onMoveUpToTopBar()
            true
        } else {
            false
        }
    }

    val scrollAwareSectionKeyHandler: (Int, Int) -> Modifier = { sectionIdx, lazyItemIdx ->
        Modifier.onPreviewKeyEvent { ev ->
            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
            when (ev.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (sectionIdx == 0) {
                        if (hero != null) {
                            scope.launch {
                                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                                    listState.animateScrollToItem(0)
                                    withFrameNanos {}
                                }
                                runCatching { heroPlayFocus.requestFocus() }
                            }
                        } else {
                            onMoveUpToTopBar()
                        }
                        true
                    } else {
                        val prevLazyIdx = lazyItemIdx - 1
                        val prevInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == prevLazyIdx }
                        if (prevInfo == null || prevInfo.offset < topPaddingPx.toInt()) {
                            scope.launch {
                                listState.animateScrollToItem(prevLazyIdx)
                                withFrameNanos {}
                                runCatching { sectionFirstFocusRequesters[sectionIdx - 1].requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (sectionIdx + 1 < sectionCount) {
                        val nextLazyIdx = lazyItemIdx + 1
                        val nextInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == nextLazyIdx }
                        if (nextInfo == null) {
                            scope.launch {
                                listState.animateScrollToItem(nextLazyIdx)
                                withFrameNanos {}
                                runCatching { sectionFirstFocusRequesters[sectionIdx + 1].requestFocus() }
                            }
                            true
                        } else {
                            false
                        }
                    } else {
                        false
                    }
                }
                else -> false
            }
        }
    }

    val verticalBringSpec = remember(topPaddingPx, bottomPaddingPx) {
        tvBringIntoViewSpec(topPaddingPx = topPaddingPx, bottomPaddingPx = bottomPaddingPx)
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides verticalBringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .background(ZenflixColors.Background),
            contentPadding = PaddingValues(bottom = 44.dp)
        ) {
            // Widescreen 10-foot Hero Spotlight
            if (hero != null) {
                item(key = "tv_hero") {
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
                                modifier = Modifier
                                    .focusGroup()
                                    .then(heroUpModifier),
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

                        if (state.heroItems.size > 1) {
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(horizontal = metrics.horizontalPadding, vertical = 28.dp)
                                    .zenflixGlass(
                                        shape = CircleShape,
                                        alpha = 0.72f,
                                        borderAlphaTop = 0.22f,
                                        borderAlphaBottom = 0.06f
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                                    .then(heroUpModifier),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                state.heroItems.forEachIndexed { idx, _ ->
                                    val active = idx == heroIdx
                                    Box(
                                        modifier = Modifier
                                            .size(width = if (active) 18.dp else 7.dp, height = 7.dp)
                                            .clip(CircleShape)
                                            .background(if (active) Color.White else Color.White.copy(alpha = 0.30f))
                                    )
                                }
                                Surface(
                                    onClick = { heroIdx = (heroIdx + 1) % state.heroItems.size },
                                    shape = ClickableSurfaceDefaults.shape(CircleShape),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = Color.White.copy(alpha = 0.14f),
                                        contentColor = Color.White,
                                        focusedContainerColor = ZenflixColors.Primary,
                                        focusedContentColor = Color.White
                                    ),
                                    border = ClickableSurfaceDefaults.border(
                                        focusedBorder = Border(BorderStroke(1.5.dp, Color.White))
                                    )
                                ) {
                                    Icon(
                                        imageVector = ZenflixIcons.SkipNext,
                                        contentDescription = "Next Spotlight",
                                        modifier = Modifier.padding(5.dp).size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Continue Watching Rail
            if (hasCw) {
                val sectionIdx = 0
                val lazyIdx = heroLazyOffset
                item(key = "tv_cw") {
                    Column(Modifier.padding(top = 10.dp)) {
                        Text(
                            text = "Continue Watching",
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 17.sp else 20.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                        )
                        CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                modifier = Modifier
                                    .focusGroup()
                                    .then(scrollAwareSectionKeyHandler(sectionIdx, lazyIdx))
                            ) {
                                itemsIndexed(state.continueWatching, key = { _, it -> "${it.titleId}_${it.episodeKey}" }) { idx, cw ->
                                    val card = cw.titleSnapshot ?: return@itemsIndexed
                                    TvContinueWatchingCard(
                                        cw = cw,
                                        card = card,
                                        widthDp = metrics.continueWidth,
                                        onClick = { onOpenTitle(cw.titleId) },
                                        modifier = if (idx == 0) Modifier.focusRequester(sectionFirstFocusRequesters[sectionIdx]) else Modifier
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Personal & Curated Rails
            itemsIndexed(allRails, key = { _, it -> it.id }) { idx, rail ->
                val sectionIdx = (if (hasCw) 1 else 0) + idx
                val lazyIdx = heroLazyOffset + sectionIdx
                TvHomeRailSection(
                    rail = rail,
                    metrics = metrics,
                    firstCardFocusRequester = sectionFirstFocusRequesters.getOrNull(sectionIdx),
                    rowModifier = scrollAwareSectionKeyHandler(sectionIdx, lazyIdx),
                    onOpenTitle = onOpenTitle
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvHomeRailSection(
    rail: HomeRail,
    metrics: TvMetrics,
    firstCardFocusRequester: FocusRequester? = null,
    rowModifier: Modifier = Modifier,
    onOpenTitle: (String) -> Unit
) {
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
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier
                    .focusGroup()
                    .then(rowModifier)
            ) {
                itemsIndexed(rail.items, key = { _, item -> "${rail.id}_${item.id}" }) { idx, item ->
                    TvFocusPosterCard(
                        card = item,
                        rankNumber = if (rail.isRanked) idx + 1 else null,
                        widthDp = metrics.posterWidth,
                        onClick = { onOpenTitle(item.id) },
                        modifier = if (idx == 0 && firstCardFocusRequester != null) {
                            Modifier.focusRequester(firstCardFocusRequester)
                        } else {
                            Modifier
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun TvBrowseScreen(
    vm: BrowseViewModel,
    onOpenTitle: (String) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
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
        onOpenTitle = onOpenTitle,
        moveDownToContentNonce = moveDownToContentNonce,
        onMoveUpToTopBar = onMoveUpToTopBar
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvBrowseContent(
    state: BrowseUiState,
    onApplyFilter: ((BrowseFilter) -> BrowseFilter) -> Unit,
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit,
    onPickSurprise: () -> Unit,
    onOpenTitle: (String) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val gridState = rememberLazyGridState()
    val surpriseFocus = remember { FocusRequester() }
    val firstCategoryFocus = remember { FocusRequester() }
    val firstSortFocus = remember { FocusRequester() }
    val fallbackActionFocus = remember { FocusRequester() }
    val firstGridItemFocus = remember { FocusRequester() }

    val shouldLoadMore by remember(state.items.size) {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= state.items.size - 8 && state.items.isNotEmpty()
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    LaunchedEffect(moveDownToContentNonce) {
        if (moveDownToContentNonce > 0) {
            runCatching { firstCategoryFocus.requestFocus() }
                .onFailure { runCatching { surpriseFocus.requestFocus() } }
        }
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
                modifier = Modifier
                    .focusGroup()
                    .onPreviewKeyEvent { ev ->
                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    onMoveUpToTopBar()
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    runCatching { firstCategoryFocus.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        } else {
                            false
                        }
                    },
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.filter != BrowseFilter()) {
                    OutlinedButton(
                        onClick = {
                            onResetFilters()
                            runCatching { firstCategoryFocus.requestFocus() }
                        },
                        colors = tvGlassButtonColors(),
                        border = tvGlassButtonBorder()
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
                    ),
                    modifier = Modifier.focusRequester(surpriseFocus)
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
            CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                LazyRow(
                    modifier = Modifier
                        .focusGroup()
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        runCatching { surpriseFocus.requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        runCatching { firstSortFocus.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        },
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
                    itemsIndexed(filters) { idx, (label, t, c) ->
                        TvGlassChip(
                            label = label,
                            selected = state.filter.type == t && state.filter.cat == c,
                            onClick = { onApplyFilter { it.copy(type = t, cat = c) } },
                            modifier = if (idx == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier
                        )
                    }
                }

                LazyRow(
                    modifier = Modifier
                        .focusGroup()
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        runCatching { firstCategoryFocus.requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        if (state.items.isNotEmpty()) {
                                            runCatching { firstGridItemFocus.requestFocus() }
                                            true
                                        } else {
                                            runCatching { fallbackActionFocus.requestFocus() }
                                            true
                                        }
                                    }
                                    else -> false
                                }
                            } else {
                                false
                            }
                        },
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val sorts = listOf(
                        "popular" to "Popular",
                        "rating" to "Top Rated",
                        "new" to "Newest",
                        "votes" to "Most Voted"
                    )
                    itemsIndexed(sorts) { idx, (s, label) ->
                        TvGlassChip(
                            label = label,
                            selected = state.filter.sort == s,
                            onClick = { onApplyFilter { it.copy(sort = s) } },
                            modifier = if (idx == 0) Modifier.focusRequester(firstSortFocus) else Modifier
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
                Button(
                    onClick = {
                        onResetFilters()
                        runCatching { firstCategoryFocus.requestFocus() }
                    },
                    colors = tvPrimaryButtonColors(),
                    border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                    modifier = Modifier
                        .focusRequester(fallbackActionFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                            ) {
                                runCatching { firstSortFocus.requestFocus() }
                                true
                            } else false
                        }
                ) { Text("Retry") }
            }
        } else if (state.items.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("No titles match these filters", color = ZenflixColors.OnSurfaceMuted, fontSize = 15.sp)
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = {
                        onResetFilters()
                        runCatching { firstCategoryFocus.requestFocus() }
                    },
                    colors = tvPrimaryButtonColors(),
                    border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                    modifier = Modifier
                        .focusRequester(fallbackActionFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                            ) {
                                runCatching { firstSortFocus.requestFocus() }
                                true
                            } else false
                        }
                ) { Text("Reset Filters") }
            }
        } else {
            val gridSpec = remember { tvBringIntoViewSpec(topPaddingPx = 8f, bottomPaddingPx = 28f) }
            CompositionLocalProvider(LocalBringIntoViewSpec provides gridSpec) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(metrics.gridMinCellWidth),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(start = 4.dp, top = 6.dp, end = 4.dp, bottom = 36.dp)
                ) {
                    itemsIndexed(state.items, key = { _, it -> it.id }) { idx, card ->
                        val isTopVisibleRow = gridState.layoutInfo.visibleItemsInfo
                            .firstOrNull { it.index == idx }?.row == 0 && gridState.firstVisibleItemIndex == 0
                        TvFocusPosterCard(
                            card = card,
                            fillWidth = true,
                            onClick = { onOpenTitle(card.id) },
                            modifier = Modifier
                                .then(if (idx == 0) Modifier.focusRequester(firstGridItemFocus) else Modifier)
                                .onPreviewKeyEvent { ev ->
                                    if (isTopVisibleRow &&
                                        ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    ) {
                                        runCatching { firstSortFocus.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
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
}

@Composable
fun TvSearchScreen(
    vm: SearchViewModel,
    onOpenTitle: (String) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val recents by vm.recentSearches.collectAsStateWithLifecycle()

    TvSearchContent(
        state = state,
        recentSearches = recents,
        onQueryChange = vm::onQueryChange,
        onUpdateFilter = vm::updateFilter,
        onToggleGenre = vm::toggleGenre,
        onApplyPreset = vm::applyPreset,
        onResetFilters = vm::resetFilters,
        onLoadMore = vm::loadMore,
        onOpenTitle = { id ->
            if (state.hasActiveQuery) {
                vm.commitSearch(state.query)
            }
            onOpenTitle(id)
        },
        moveDownToContentNonce = moveDownToContentNonce,
        onMoveUpToTopBar = onMoveUpToTopBar
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSearchContent(
    state: SearchUiState,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onToggleGenre: (String) -> Unit = { g -> onUpdateFilter { it.toggleGenre(g) } },
    onApplyPreset: (SearchDiscoveryPreset) -> Unit = { p -> onUpdateFilter { p.filter } },
    onResetFilters: () -> Unit,
    onLoadMore: () -> Unit = {},
    onOpenTitle: (String) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val searchFieldFocus = remember { FocusRequester() }
    val clearBtnFocus = remember { FocusRequester() }
    val resetBtnFocus = remember { FocusRequester() }
    val firstFilterFocus = remember { FocusRequester() }
    val firstSortFocus = remember { FocusRequester() }
    val firstResultFocus = remember { FocusRequester() }
    val emptyResetFocus = remember { FocusRequester() }
    val gridState = rememberLazyGridState()
    var searchFocused by remember { mutableStateOf(false) }
    var isEditing by remember { mutableStateOf(false) }

    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = state.query, selection = TextRange(state.query.length)))
    }

    LaunchedEffect(state.query) {
        if (state.query != textFieldValue.text) {
            textFieldValue = TextFieldValue(
                text = state.query,
                selection = TextRange(state.query.length)
            )
        }
    }

    LaunchedEffect(moveDownToContentNonce) {
        if (moveDownToContentNonce > 0) {
            isEditing = false
            runCatching { searchFieldFocus.requestFocus() }
            textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
        }
    }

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
                    value = textFieldValue,
                    onValueChange = { incoming ->
                        textFieldValue = incoming
                        if (incoming.text != state.query) {
                            onQueryChange(incoming.text)
                        }
                    },
                    readOnly = !isEditing,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(ZenflixColors.Secondary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            isEditing = false
                            keyboardController?.hide()
                            runCatching { firstFilterFocus.requestFocus() }
                                .onFailure { focusManager.moveFocus(FocusDirection.Down) }
                        }
                    ),
                    decorationBox = { innerTextField ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (textFieldValue.text.isEmpty()) {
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
                        .focusRequester(searchFieldFocus)
                        .onFocusChanged { focusState ->
                            val nowFocused = focusState.isFocused
                            if (nowFocused && !searchFocused) {
                                // Always place cursor at the end on re-focus so Backspace deletes previous text
                                textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
                            }
                            if (!nowFocused) {
                                isEditing = false
                            }
                            searchFocused = nowFocused
                        }
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                            when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> {
                                    isEditing = false
                                    keyboardController?.hide()
                                    onMoveUpToTopBar()
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    isEditing = false
                                    keyboardController?.hide()
                                    val focused = runCatching { firstFilterFocus.requestFocus(); true }.getOrDefault(false)
                                    if (!focused) focusManager.moveFocus(FocusDirection.Down)
                                    true
                                }
                                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                    if (!isEditing || textFieldValue.selection.end >= textFieldValue.text.length) {
                                        when {
                                            state.query.isNotEmpty() -> {
                                                isEditing = false
                                                keyboardController?.hide()
                                                runCatching { clearBtnFocus.requestFocus() }
                                                true
                                            }
                                            !state.filter.isDefault -> {
                                                isEditing = false
                                                keyboardController?.hide()
                                                runCatching { resetBtnFocus.requestFocus() }
                                                true
                                            }
                                            else -> !isEditing
                                        }
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DEL -> {
                                    if (!isEditing) {
                                        if (textFieldValue.text.isNotEmpty()) {
                                            val updated = textFieldValue.text.dropLast(1)
                                            textFieldValue = TextFieldValue(updated, TextRange(updated.length))
                                            onQueryChange(updated)
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_BACK -> {
                                    if (isEditing) {
                                        isEditing = false
                                        keyboardController?.hide()
                                        true
                                    } else {
                                        false
                                    }
                                }
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                    isEditing = true
                                    textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
                                    keyboardController?.show()
                                    true
                                }
                                else -> {
                                    if (!isEditing && ev.nativeKeyEvent.unicodeChar > 0) {
                                        isEditing = true
                                        textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
                                    }
                                    false
                                }
                            }
                        }
                )
                if (state.query.isNotEmpty()) {
                    Surface(
                        onClick = {
                            onQueryChange("")
                            textFieldValue = TextFieldValue("", TextRange(0))
                            runCatching { searchFieldFocus.requestFocus() }
                        },
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White.copy(alpha = 0.12f),
                            focusedContainerColor = ZenflixColors.Primary
                        ),
                        border = ClickableSurfaceDefaults.border(
                            focusedBorder = Border(BorderStroke(1.5.dp, Color.White))
                        ),
                        modifier = Modifier
                            .focusRequester(clearBtnFocus)
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                    when (ev.nativeKeyEvent.keyCode) {
                                        KeyEvent.KEYCODE_DPAD_UP -> {
                                            onMoveUpToTopBar()
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            runCatching { firstFilterFocus.requestFocus() }
                                            true
                                        }
                                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                                            runCatching { searchFieldFocus.requestFocus() }
                                            true
                                        }
                                        else -> false
                                    }
                                } else false
                            }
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
                    onClick = {
                        onResetFilters()
                        runCatching { searchFieldFocus.requestFocus() }
                    },
                    colors = OutlinedButtonDefaults.colors(
                        containerColor = ZenflixColors.Primary.copy(alpha = 0.25f),
                        contentColor = Color.White,
                        focusedContainerColor = ZenflixColors.Primary,
                        focusedContentColor = Color.White
                    ),
                    border = OutlinedButtonDefaults.border(
                        border = Border(BorderStroke(1.dp, ZenflixColors.Primary)),
                        focusedBorder = Border(BorderStroke(2.dp, Color.White))
                    ),
                    modifier = Modifier
                        .focusRequester(resetBtnFocus)
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        onMoveUpToTopBar()
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        runCatching { firstFilterFocus.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        }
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
            CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                LazyRow(
                    modifier = Modifier
                        .focusGroup()
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                when (ev.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_DPAD_UP -> {
                                        runCatching { searchFieldFocus.requestFocus() }
                                        true
                                    }
                                    KeyEvent.KEYCODE_DPAD_DOWN -> {
                                        runCatching { firstSortFocus.requestFocus() }
                                        true
                                    }
                                    else -> false
                                }
                            } else false
                        },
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
                    items(SearchRuntimeRange.entries.filter { it != SearchRuntimeRange.ANY }) { rt ->
                        TvGlassChip(
                            label = rt.label,
                            selected = state.filter.runtimeRange == rt,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(runtimeRange = if (it.runtimeRange == rt) SearchRuntimeRange.ANY else rt)
                                }
                            }
                        )
                    }
                    if (state.filter.type == SearchMediaType.ALL || state.filter.type.isSeriesLike) {
                        items(SearchSeriesStatus.entries.filter { it != SearchSeriesStatus.ANY }) { st ->
                            TvGlassChip(
                                label = st.label,
                                selected = state.filter.status == st,
                                onClick = {
                                    onUpdateFilter {
                                        it.copy(status = if (it.status == st) SearchSeriesStatus.ANY else st)
                                    }
                                }
                            )
                        }
                    }
                    items(SearchYearRange.entries.filter { it != SearchYearRange.ANY }) { yr ->
                        TvGlassChip(
                            label = yr.label,
                            selected = state.filter.yearRange == yr,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(yearRange = if (it.yearRange == yr) SearchYearRange.ANY else yr, exactYear = null)
                                }
                            }
                        )
                    }
                    items(SEARCH_COUNTRY_OPTIONS.take(5)) { opt ->
                        TvGlassChip(
                            label = opt.label,
                            selected = state.filter.country == opt.apiValue,
                            onClick = {
                                onUpdateFilter {
                                    it.copy(country = if (it.country == opt.apiValue) "" else opt.apiValue)
                                }
                            }
                        )
                    }
                    items(SEARCH_SERVICE_OPTIONS.take(5)) { opt ->
                        TvGlassChip(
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

                LazyRow(
                    modifier = Modifier
                        .focusGroup()
                        .onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                            ) {
                                runCatching { firstFilterFocus.requestFocus() }
                                true
                            } else false
                        },
                    contentPadding = PaddingValues(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(SearchSort.entries) { idx, sortOpt ->
                        TvGlassChip(
                            label = "Sort: ${sortOpt.label}",
                            selected = state.filter.sort == sortOpt,
                            onClick = { onUpdateFilter { it.copy(sort = sortOpt) } },
                            modifier = if (idx == 0) Modifier.focusRequester(firstSortFocus) else Modifier
                        )
                    }
                    item {
                        TvGlassChip(
                            label = "All Genres",
                            selected = state.filter.genres.isEmpty(),
                            onClick = { onUpdateFilter { it.copy(genres = emptyList()) } }
                        )
                    }
                    items(state.availableGenres) { genre ->
                        TvGlassChip(
                            label = genre,
                            selected = state.filter.hasGenre(genre),
                            onClick = { onToggleGenre(genre) }
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        if (!state.hasActiveQuery && state.filter.isDefault) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .zenflixGlass(
                        shape = RoundedCornerShape(16.dp),
                        alpha = 0.68f
                    )
                    .padding(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (recentSearches.isNotEmpty()) {
                    Text(
                        text = "Recent Searches",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp)
                    )
                    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                        LazyRow(
                            modifier = Modifier
                                .focusGroup()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    ) {
                                        runCatching { firstSortFocus.requestFocus() }
                                        true
                                    } else false
                                },
                            contentPadding = PaddingValues(horizontal = 20.dp),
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
                    }
                }
                Text(
                    text = "Quick Filter Combos (No Typing Needed)",
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
                CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                    LazyRow(
                        modifier = Modifier
                            .focusGroup()
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                ) {
                                    runCatching { firstSortFocus.requestFocus() }
                                    true
                                } else false
                            },
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(SEARCH_DISCOVERY_PRESETS) { preset ->
                            TvGlassChip(
                                label = preset.title,
                                selected = false,
                                onClick = { onApplyPreset(preset) }
                            )
                        }
                    }
                }
            }
        } else {
            val shouldLoadMore by remember(state.canLoadMore, displayed.size) {
                derivedStateOf {
                    val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    state.canLoadMore && displayed.isNotEmpty() && lastVisible >= displayed.size - 8
                }
            }
            LaunchedEffect(shouldLoadMore) {
                if (shouldLoadMore) onLoadMore()
            }
            val summary = when {
                state.isSearching && displayed.isEmpty() ->
                    if (state.isDiscoveryMode) "Finding matching titles..." else "Searching..."
                state.isDiscoveryMode && state.total > 0 ->
                    "${displayed.size} of ${java.text.NumberFormat.getIntegerInstance().format(state.total)} matches"
                !state.filter.isDefault && state.rawDisplayedCount > 0 ->
                    "${displayed.size} of ${state.rawDisplayedCount} matches"
                else -> "${displayed.size} results"
            }
            Text(summary, color = ZenflixColors.OnSurfaceMuted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(10.dp))

            if (state.isSearching && displayed.isEmpty()) {
                TvPosterGridSkeleton(metrics = metrics)
            } else if (displayed.isEmpty()) {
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
                            onClick = {
                                onResetFilters()
                                runCatching { searchFieldFocus.requestFocus() }
                            },
                            colors = ButtonDefaults.colors(containerColor = ZenflixColors.Primary, contentColor = Color.White),
                            modifier = Modifier
                                .focusRequester(emptyResetFocus)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    ) {
                                        runCatching { firstSortFocus.requestFocus() }
                                        true
                                    } else false
                                }
                        ) {
                            Text("Reset Filters", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val gridSpec = remember { tvBringIntoViewSpec(topPaddingPx = 8f, bottomPaddingPx = 28f) }
                CompositionLocalProvider(LocalBringIntoViewSpec provides gridSpec) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(metrics.gridMinCellWidth),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                        contentPadding = PaddingValues(start = 4.dp, top = 6.dp, end = 4.dp, bottom = 36.dp)
                    ) {
                        itemsIndexed(displayed, key = { _, it -> it.id }) { idx, card ->
                            val isTopVisibleRow = gridState.layoutInfo.visibleItemsInfo
                                .firstOrNull { it.index == idx }?.row == 0 && gridState.firstVisibleItemIndex == 0
                            TvFocusPosterCard(
                                card = card,
                                fillWidth = true,
                                onClick = { onOpenTitle(card.id) },
                                modifier = Modifier
                                    .then(if (idx == 0) Modifier.focusRequester(firstResultFocus) else Modifier)
                                    .onPreviewKeyEvent { ev ->
                                        if (isTopVisibleRow &&
                                            ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            runCatching { firstSortFocus.requestFocus() }
                                            true
                                        } else {
                                            false
                                        }
                                    }
                            )
                        }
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
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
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
        onOpenTitle = onOpenTitle,
        moveDownToContentNonce = moveDownToContentNonce,
        onMoveUpToTopBar = onMoveUpToTopBar
    )
}

@Composable
fun TvSettingsScreen(
    libraryVm: LibraryViewModel,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val lState by libraryVm.uiState.collectAsStateWithLifecycle()
    TvSettingsContent(
        libraryState = lState,
        onSetLiteMode = libraryVm::setLiteMode,
        onUpdateSettings = libraryVm::updateSettings,
        updateState = updateState,
        onCheckUpdates = onCheckUpdates,
        moveDownToContentNonce = moveDownToContentNonce,
        onMoveUpToTopBar = onMoveUpToTopBar
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvTonightAndLibraryContent(
    tonightState: TonightUiState,
    libraryState: LibraryUiState,
    onSelectMood: (String) -> Unit,
    onSelectMaxMinutes: (Int?) -> Unit,
    onRollPicks: () -> Unit,
    onSwitchProfile: (String) -> Unit,
    onOpenTitle: (String) -> Unit,
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val density = LocalDensity.current
    val topPaddingPx = with(density) { topBarClearance.toPx() }
    val bottomPaddingPx = with(density) { 24.dp.toPx() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val spinPicksFocus = remember { FocusRequester() }
    val firstMoodFocus = remember { FocusRequester() }

    LaunchedEffect(moveDownToContentNonce) {
        if (moveDownToContentNonce > 0) {
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                listState.animateScrollToItem(0)
                withFrameNanos {}
            }
            runCatching { firstMoodFocus.requestFocus() }
                .onFailure { runCatching { spinPicksFocus.requestFocus() } }
        }
    }

    val listBringSpec = remember(topPaddingPx, bottomPaddingPx) {
        tvBringIntoViewSpec(topPaddingPx = topPaddingPx, bottomPaddingPx = bottomPaddingPx)
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides listBringSpec) {
        LazyColumn(
            state = listState,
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
                            ),
                            modifier = Modifier
                                .focusRequester(spinPicksFocus)
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) {
                                        when (ev.nativeKeyEvent.keyCode) {
                                            KeyEvent.KEYCODE_DPAD_UP -> {
                                                onMoveUpToTopBar()
                                                true
                                            }
                                            KeyEvent.KEYCODE_DPAD_DOWN -> {
                                                runCatching { firstMoodFocus.requestFocus() }
                                                true
                                            }
                                            else -> false
                                        }
                                    } else false
                                }
                        ) {
                            Icon(ZenflixIcons.Dice, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("Spin 5 Picks", fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                        LazyRow(
                            modifier = Modifier
                                .focusGroup()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                    ) {
                                        runCatching { spinPicksFocus.requestFocus() }
                                        true
                                    } else false
                                },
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
                            itemsIndexed(moods) { idx, (key, label) ->
                                TvGlassChip(
                                    label = label,
                                    selected = tonightState.mood == key,
                                    onClick = { onSelectMood(key) },
                                    modifier = if (idx == 0) Modifier.focusRequester(firstMoodFocus) else Modifier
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
                                    .padding(vertical = 18.dp, horizontal = 16.dp),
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
                    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                        LazyRow(
                            modifier = Modifier
                                .focusGroup()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                        listState.firstVisibleItemIndex > 0
                                    ) {
                                        scope.launch {
                                            listState.animateScrollToItem(0)
                                            withFrameNanos {}
                                            runCatching { firstMoodFocus.requestFocus() }
                                        }
                                        true
                                    } else false
                                },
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
                    Spacer(Modifier.height(10.dp))
                    if (libraryState.libraryItems.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ZenflixColors.SurfaceCard.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .padding(vertical = 14.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No saved titles yet — open any title and select Add to Library.",
                                color = ZenflixColors.OnSurfaceMuted,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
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
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TvSettingsContent(
    libraryState: LibraryUiState,
    onSetLiteMode: (LiteGraphicsMode) -> Unit,
    onUpdateSettings: ((PlayerSettingsPrefs) -> PlayerSettingsPrefs) -> Unit,
    updateState: AppUpdateUiState = AppUpdateUiState(),
    onCheckUpdates: () -> Unit = {},
    moveDownToContentNonce: Int = 0,
    onMoveUpToTopBar: () -> Unit = {}
) {
    val metrics = rememberTvMetrics()
    val topBarClearance = LocalTvTopBarClearance.current
    val density = LocalDensity.current
    val topPaddingPx = with(density) { topBarClearance.toPx() }
    val bottomPaddingPx = with(density) { 24.dp.toPx() }
    val listState = rememberLazyListState()
    val firstChipFocus = remember { FocusRequester() }

    LaunchedEffect(moveDownToContentNonce) {
        if (moveDownToContentNonce > 0) {
            if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                listState.animateScrollToItem(0)
                withFrameNanos {}
            }
            runCatching { firstChipFocus.requestFocus() }
        }
    }

    val listBringSpec = remember(topPaddingPx, bottomPaddingPx) {
        tvBringIntoViewSpec(topPaddingPx = topPaddingPx, bottomPaddingPx = bottomPaddingPx)
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides listBringSpec) {
        LazyColumn(
            state = listState,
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
            // TV Performance Mode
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
                    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                        LazyRow(
                            modifier = Modifier
                                .focusGroup()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                        ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                                        listState.firstVisibleItemIndex == 0
                                    ) {
                                        onMoveUpToTopBar()
                                        true
                                    } else false
                                },
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(LiteGraphicsMode.entries) { idx, mode ->
                                TvGlassChip(
                                    label = mode.label,
                                    selected = libraryState.settings.liteGraphicsMode == mode,
                                    onClick = { onSetLiteMode(mode) },
                                    modifier = if (idx == 0) Modifier.focusRequester(firstChipFocus) else Modifier
                                )
                            }
                        }
                    }
                }
            }

            // Anime Sources & Preferences
            item {
                val includeAdult = libraryState.settings.allowAdultAnimeSources && !libraryState.activeProfile.isKids
                val providers = remember(includeAdult) { AnimeProviderCatalog.selectableProviders(includeAdult) }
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
                        text = "Anime Sources & Playback (${providers.count { it.id !in libraryState.settings.disabledAnimeProviders }}/${providers.size} active)",
                        color = Color.White,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(10.dp))
                    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                        LazyRow(
                            modifier = Modifier.focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                TvGlassChip(
                                    label = "Prefer Dub: ${if (libraryState.settings.preferDubForAnime) "ON" else "OFF"}",
                                    selected = libraryState.settings.preferDubForAnime,
                                    onClick = { onUpdateSettings { it.copy(preferDubForAnime = !it.preferDubForAnime) } }
                                )
                            }
                            if (!libraryState.activeProfile.isKids) {
                                item {
                                    TvGlassChip(
                                        label = "Adult Sources: ${if (libraryState.settings.allowAdultAnimeSources) "ON" else "OFF"}",
                                        selected = libraryState.settings.allowAdultAnimeSources,
                                        onClick = { onUpdateSettings { it.copy(allowAdultAnimeSources = !it.allowAdultAnimeSources) } }
                                    )
                                }
                            }
                            item {
                                TvGlassChip(
                                    label = "Preferred: Auto",
                                    selected = libraryState.settings.preferredAnimeProvider == null,
                                    onClick = { onUpdateSettings { it.copy(preferredAnimeProvider = null) } }
                                )
                            }
                            items(providers.take(8), key = { "pref_${it.id}" }) { desc ->
                                TvGlassChip(
                                    label = "Prefer: ${desc.label}",
                                    selected = libraryState.settings.preferredAnimeProvider == desc.id,
                                    onClick = {
                                        onUpdateSettings {
                                            it.copy(preferredAnimeProvider = if (it.preferredAnimeProvider == desc.id) null else desc.id)
                                        }
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Toggle Providers", color = ZenflixColors.OnSurfaceMuted, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        LazyRow(
                            modifier = Modifier.focusGroup(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(providers, key = { "toggle_${it.id}" }) { desc ->
                                val enabled = desc.id !in libraryState.settings.disabledAnimeProviders
                                TvGlassChip(
                                    label = "${desc.label}: ${if (enabled) "ON" else "OFF"}",
                                    selected = enabled,
                                    onClick = {
                                        onUpdateSettings { cur ->
                                            val next = cur.disabledAnimeProviders.toMutableSet()
                                            if (enabled) next.add(desc.id) else next.remove(desc.id)
                                            cur.copy(disabledAnimeProviders = next)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Index 5: App Version & Updates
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
}
