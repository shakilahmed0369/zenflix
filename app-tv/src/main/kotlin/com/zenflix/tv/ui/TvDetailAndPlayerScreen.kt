@file:kotlin.OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.zenflix.tv.ui

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.OutlinedButtonDefaults
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.player.AudioTrackOption
import com.zenflix.core.player.EmbedWebViewFactory
import com.zenflix.core.player.ResolvedPlayableSource
import com.zenflix.core.player.SourceKind
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.player.VideoQualityOption
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.DualSubtitleOverlay
import com.zenflix.core.ui.components.formatDurationMinutes
import com.zenflix.core.ui.components.formatTimeMs
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.DetailUiState
import com.zenflix.core.ui.vm.DetailViewModel
import com.zenflix.core.ui.vm.PlayerScreenUiState
import com.zenflix.core.ui.vm.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvDetailScreen(
    vm: DetailViewModel,
    onBack: () -> Unit,
    onPlay: (String, Int?, Int?) -> Unit,
    onOpenTitle: (String) -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    TvDetailContent(
        titleId = vm.titleId,
        state = state,
        onRetry = vm::load,
        onSelectSeason = vm::selectSeason,
        onToggleLibrary = {
            val nextFolder = if (state.libraryEntry == null) LibraryFolder.PLAN else null
            vm.setLibraryFolder(nextFolder)
        },
        onBack = onBack,
        onPlay = onPlay,
        onOpenTitle = onOpenTitle
    )
}

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun TvDetailContent(
    titleId: String,
    state: DetailUiState,
    onRetry: () -> Unit,
    onSelectSeason: (Int) -> Unit,
    onToggleLibrary: () -> Unit,
    onBack: () -> Unit,
    onPlay: (String, Int?, Int?) -> Unit,
    onOpenTitle: (String) -> Unit
) {
    val metrics = rememberTvMetrics()
    val bundle = state.bundle

    if (state.isLoading && bundle == null) {
        Box(Modifier.fillMaxSize().background(ZenflixColors.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (bundle == null) {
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
            Text(state.error ?: "Failed to load title details", color = Color.White, fontSize = 16.sp)
            Spacer(Modifier.height(14.dp))
            Row(modifier = Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onRetry,
                    colors = tvPrimaryButtonColors(),
                    border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                    modifier = Modifier.focusRequester(retryFocus)
                ) { Text("Retry", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onBack,
                    colors = tvGlassButtonColors(),
                    border = tvGlassButtonBorder()
                ) { Text("Back") }
            }
        }
        return
    }

    val data = bundle.data
    val card = data.row
    val accent = parseHexColorOrDefault(card.accentHex, ZenflixColors.Primary)
    val backdropUrl = ImageUrlResolver.resolveBackdrop(data.art ?: card.backdrop, 1280)
        ?: ImageUrlResolver.resolvePoster(card.poster, 480)
    val logoUrl = ImageUrlResolver.resolveLogo(card.logo, 400)
    val currentSeason = data.seasons.firstOrNull { it.number == state.selectedSeason }
    val playFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item(key = "tv_detail_hero") {
            LaunchedEffect(bundle.data.id) {
                withFrameNanos {}
                runCatching { playFocus.requestFocus() }
            }
            Box(Modifier.fillMaxWidth().height(metrics.detailHeroHeight)) {
                AsyncImage(
                    model = backdropUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to ZenflixColors.Background,
                                0.50f to ZenflixColors.Background.copy(alpha = 0.72f),
                                0.85f to Color.Transparent
                            )
                        )
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.45f to Color.Transparent,
                                1f to ZenflixColors.Background
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(horizontal = metrics.horizontalPadding, vertical = 24.dp)
                        .widthIn(max = metrics.heroContentMaxWidth)
                ) {
                    if (logoUrl != null) {
                        AsyncImage(
                            model = logoUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            modifier = Modifier
                                .height(if (metrics.isCompact) 54.dp else 80.dp)
                                .width(if (metrics.isCompact) 220.dp else 310.dp)
                        )
                    } else {
                        Text(
                            card.title,
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 24.sp else 34.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (card.year > 0) {
                            BadgePill("${card.year}", containerColor = ZenflixColors.SurfaceElevated.copy(alpha = 0.85f))
                        }
                        if (card.runtimeMinutes > 0 && !card.isSeries) {
                            BadgePill(formatDurationMinutes(card.runtimeMinutes), containerColor = ZenflixColors.SurfaceElevated.copy(alpha = 0.85f))
                        }
                        card.rating?.let {
                            BadgePill("★ %.1f".format(it), containerColor = Color(0xFF0A0F1A).copy(alpha = 0.82f), textColor = ZenflixColors.Gold)
                        }
                        if (card.isUhd) {
                            BadgePill("4K UHD", containerColor = Color(0xFF0A0F1A).copy(alpha = 0.82f), textColor = ZenflixColors.Secondary)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (data.story.isNotBlank()) {
                        Text(
                            text = data.story,
                            color = ZenflixColors.OnSurface,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onPlay(titleId, state.smartPlay.season, state.smartPlay.episode) },
                            colors = ButtonDefaults.colors(
                                containerColor = accent,
                                contentColor = Color.Black,
                                focusedContainerColor = Color.White,
                                focusedContentColor = Color.Black
                            ),
                            border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                            modifier = Modifier.focusRequester(playFocus)
                        ) {
                            Icon(ZenflixIcons.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(state.smartPlay.buttonLabel, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onToggleLibrary,
                            colors = OutlinedButtonDefaults.colors(
                                containerColor = ZenflixColors.Surface.copy(alpha = 0.78f),
                                contentColor = Color.White,
                                focusedContainerColor = Color.White.copy(alpha = 0.22f),
                                focusedContentColor = Color.White
                            ),
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.26f))),
                                focusedBorder = Border(BorderStroke(2.dp, Color.White))
                            )
                        ) {
                            Icon(
                                if (state.libraryEntry != null) ZenflixIcons.Check else ZenflixIcons.BookmarkAdd,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(state.libraryEntry?.folder?.label ?: "Add to Library")
                        }
                        OutlinedButton(
                            onClick = onBack,
                            colors = OutlinedButtonDefaults.colors(
                                containerColor = ZenflixColors.Surface.copy(alpha = 0.78f),
                                contentColor = Color.White,
                                focusedContainerColor = Color.White.copy(alpha = 0.22f),
                                focusedContentColor = Color.White
                            ),
                            border = OutlinedButtonDefaults.border(
                                border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.26f))),
                                focusedBorder = Border(BorderStroke(2.dp, Color.White))
                            )
                        ) {
                            Icon(ZenflixIcons.ArrowBack, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Back")
                        }
                    }
                }
            }
        }

        if (data.seasons.isNotEmpty() && currentSeason != null) {
            item(key = "tv_seasons") {
                Column(Modifier.padding(top = 14.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .focusGroup()
                            .onPreviewKeyEvent { ev ->
                                if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                    ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                ) {
                                    scope.launch {
                                        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                                            listState.animateScrollToItem(0)
                                            withFrameNanos {}
                                        }
                                        runCatching { playFocus.requestFocus() }
                                    }
                                    true
                                } else false
                            }
                    ) {
                        items(data.seasons, key = { it.number }) { s ->
                            TvGlassChip(
                                label = "Season ${s.number}",
                                selected = s.number == currentSeason.number,
                                onClick = { onSelectSeason(s.number) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .focusGroup()
                            .then(
                                if (data.seasons.isEmpty()) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            scope.launch {
                                                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                                                    listState.animateScrollToItem(0)
                                                    withFrameNanos {}
                                                }
                                                runCatching { playFocus.requestFocus() }
                                            }
                                            true
                                        } else false
                                    }
                                } else Modifier
                            )
                    ) {
                        items(currentSeason.eps, key = { "${currentSeason.number}_${it.number}" }) { ep ->
                            val epKey = "s${currentSeason.number}e${ep.number}"
                            val prog = state.progressMap[epKey]
                            TvEpisodeCard(
                                episode = ep,
                                progressFraction = prog?.progressFraction,
                                fallbackBackdropUrl = backdropUrl,
                                widthDp = if (metrics.isCompact) 210.dp else 256.dp,
                                onClick = { onPlay(titleId, currentSeason.number, ep.number) }
                            )
                        }
                    }
                }
            }
        }

        if (bundle.similar.isNotEmpty()) {
            item(key = "tv_similar") {
                Column(Modifier.padding(top = 24.dp)) {
                    Text(
                        "More Like This",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = metrics.horizontalPadding, vertical = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier
                            .focusGroup()
                            .then(
                                if (data.seasons.isEmpty()) {
                                    Modifier.onPreviewKeyEvent { ev ->
                                        if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                            ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP
                                        ) {
                                            scope.launch {
                                                if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
                                                    listState.animateScrollToItem(0)
                                                    withFrameNanos {}
                                                }
                                                runCatching { playFocus.requestFocus() }
                                            }
                                            true
                                        } else false
                                    }
                                } else Modifier
                            )
                    ) {
                        items(bundle.similar, key = { it.id }) { sim ->
                            TvFocusPosterCard(card = sim, widthDp = metrics.posterWidth, onClick = { onOpenTitle(sim.id) })
                        }
                    }
                }
            }
        }
    }
    }
}

@OptIn(UnstableApi::class, ExperimentalTvMaterial3Api::class)
@Composable
fun TvPlayerScreen(
    vm: PlayerViewModel,
    onBack: () -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { vm.persistProgressOnExit() }
    }

    TvPlayerContent(
        state = state,
        onTogglePlayPause = vm.playerController::togglePlayPause,
        onSeekBy = vm.playerController::seekBy,
        onSkipActive = vm.playerController::skipActiveSegment,
        onSelectQuality = vm::selectVideoQuality,
        onSelectSource = vm::selectSource,
        onSelectAudio = vm::selectAudioTrack,
        onSelectSubtitle = vm::selectPrimarySubtitle,
        onSelectSpeed = vm::setSpeed,
        onSelectAspect = vm::setAspectMode,
        onNextEpisode = vm::playNextEpisodeIfAvailable,
        onRetryLoad = { vm.loadEpisode(state.season, state.episode) },
        onBack = onBack,
        videoContent = { source ->
            if (source?.kind == SourceKind.EMBED_WEB) {
                var extractingOverlay by remember(source.id) { mutableStateOf(true) }
                LaunchedEffect(source.id) {
                    delay(5_500L)
                    extractingOverlay = false
                }
                val embedLoadUrl = remember(source.id, source.url, state.embedStartPositionMs) {
                    EmbedWebViewFactory.buildEmbedLoadUrl(source.url, state.embedStartPositionMs)
                }
                key(source.id, embedLoadUrl) {
                    AndroidView(
                        factory = { ctx ->
                            EmbedWebViewFactory.createEmbedPlayerView(
                                context = ctx,
                                embedUrl = embedLoadUrl,
                                startPositionMs = state.embedStartPositionMs,
                                customHeaders = source.requestHeaders,
                                onStreamSniffed = { url, referer, isHls ->
                                    vm.promoteSniffedStream(url, referer, isHls)
                                },
                                onProgress = { posMs, durMs ->
                                    vm.onEmbedProgress(source.id, posMs, durMs)
                                }
                            )
                        },
                        onRelease = { webView ->
                            webView.stopLoading()
                            webView.loadUrl("about:blank")
                            webView.destroy()
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (extractingOverlay) {
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(12.dp))
                            Text("Securing native stream...", color = Color.White, fontSize = 16.sp)
                        }
                    }
                }
            } else {
                val resizeMode = when (state.runtime.aspectMode) {
                    AspectMode.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    AspectMode.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    AspectMode.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    AspectMode.STRETCH -> AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH
                }
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            player = vm.playerController.getOrCreatePlayer()
                            this.resizeMode = resizeMode
                        }
                    },
                    update = { pv -> pv.resizeMode = resizeMode },
                    onRelease = { pv -> pv.player = null },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun TvPlayerContent(
    state: PlayerScreenUiState,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSkipActive: () -> Unit,
    onSelectQuality: (VideoQualityOption?) -> Unit,
    onSelectSource: (ResolvedPlayableSource) -> Unit,
    onSelectAudio: (AudioTrackOption) -> Unit,
    onSelectSubtitle: (SubtitleTrackDto?) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectAspect: (AspectMode) -> Unit,
    onNextEpisode: () -> Unit,
    onRetryLoad: () -> Unit,
    onBack: () -> Unit,
    videoContent: @Composable (ResolvedPlayableSource?) -> Unit = { Box(Modifier.fillMaxSize().background(Color.Black)) }
) {
    val metrics = rememberTvMetrics()
    var hudVisible by remember { mutableStateOf(true) }
    var activeDrawer by remember { mutableIntStateOf(0) } // 0=none, 1=sources, 2=audio&subs, 3=speed/aspect, 4=quality
    var seekFlashSeconds by remember { mutableIntStateOf(0) }
    var seekFlashNonce by remember { mutableIntStateOf(0) }
    var hudInteractionNonce by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }
    val qualityBtnFocus = remember { FocusRequester() }
    val sourcesBtnFocus = remember { FocusRequester() }
    val audioSubsBtnFocus = remember { FocusRequester() }
    val speedBtnFocus = remember { FocusRequester() }
    val drawerFirstFocus = remember { FocusRequester() }
    val errorRetryFocus = remember { FocusRequester() }

    val focusDrawerTrigger: (Int) -> Unit = { drawerId ->
        when (drawerId) {
            4 -> runCatching { qualityBtnFocus.requestFocus() }
            1 -> runCatching { sourcesBtnFocus.requestFocus() }
            2 -> runCatching { audioSubsBtnFocus.requestFocus() }
            3 -> runCatching { speedBtnFocus.requestFocus() }
            else -> runCatching { playBtnFocus.requestFocus() }
        }
    }

    val closeDrawerAndRestoreFocus: (Int) -> Unit = { prevDrawer ->
        activeDrawer = 0
        focusDrawerTrigger(prevDrawer)
    }

    LaunchedEffect(activeDrawer) {
        if (activeDrawer != 0 && hudVisible && state.error == null) {
            withFrameNanos {}
            runCatching { drawerFirstFocus.requestFocus() }
        }
    }

    LaunchedEffect(seekFlashNonce) {
        if (seekFlashSeconds != 0) {
            delay(900L)
            seekFlashSeconds = 0
        }
    }

    LaunchedEffect(state.error) {
        if (state.error != null) {
            runCatching { errorRetryFocus.requestFocus() }
        }
    }

    LaunchedEffect(hudVisible, state.error) {
        if (state.error != null) return@LaunchedEffect
        if (hudVisible) {
            runCatching { playBtnFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(hudVisible, activeDrawer, state.runtime.isPlaying, hudInteractionNonce) {
        if (hudVisible && activeDrawer == 0 && state.runtime.isPlaying && state.error == null) {
            delay(5_000L)
            hudVisible = false
        }
    }

    val activeSource = state.activeSource

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                if (hudVisible) hudInteractionNonce++
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_BACK -> {
                        when {
                            activeDrawer != 0 -> {
                                closeDrawerAndRestoreFocus(activeDrawer)
                                true
                            }
                            hudVisible && state.error == null -> {
                                hudVisible = false
                                true
                            }
                            else -> {
                                onBack()
                                true
                            }
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                    KeyEvent.KEYCODE_MEDIA_PLAY,
                    KeyEvent.KEYCODE_MEDIA_PAUSE,
                    KeyEvent.KEYCODE_SPACE -> {
                        onTogglePlayPause()
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_NEXT -> {
                        if (state.nextEpisode != null) {
                            onNextEpisode()
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        onSeekBy(-10_000L)
                        seekFlashSeconds = if (seekFlashSeconds < 0) seekFlashSeconds - 10 else -10
                        seekFlashNonce++
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        onSeekBy(10_000L)
                        seekFlashSeconds = if (seekFlashSeconds > 0) seekFlashSeconds + 10 else 10
                        seekFlashNonce++
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (!hudVisible && state.error == null) {
                            onTogglePlayPause()
                            hudVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!hudVisible && state.error == null) {
                            onSeekBy(-10_000L)
                            seekFlashSeconds = if (seekFlashSeconds < 0) seekFlashSeconds - 10 else -10
                            seekFlashNonce++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!hudVisible && state.error == null) {
                            onSeekBy(10_000L)
                            seekFlashSeconds = if (seekFlashSeconds > 0) seekFlashSeconds + 10 else 10
                            seekFlashNonce++
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> {
                        if (!hudVisible && state.error == null) {
                            hudVisible = true
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        videoContent(activeSource)

        if (activeSource?.kind != SourceKind.EMBED_WEB) {
            DualSubtitleOverlay(
                primaryText = state.runtime.primaryCueText,
                secondaryText = state.runtime.secondaryCueText,
                style = state.captionStyle,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (hudVisible) (if (activeDrawer != 0) 210.dp else 130.dp) else 24.dp)
            )
        }

        if (state.isResolving || state.runtime.isBuffering) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        if (seekFlashSeconds != 0) {
            val isForward = seekFlashSeconds > 0
            val label = if (isForward) "+${seekFlashSeconds}s" else "${seekFlashSeconds}s"
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(if (isForward) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = metrics.horizontalPadding)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (isForward) ZenflixIcons.FastForward else ZenflixIcons.Rewind,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Skip Intro / Credits button when HUD is hidden
        if (!hudVisible) {
            state.runtime.activeSkip?.let { skip ->
                Button(
                    onClick = onSkipActive,
                    colors = tvPrimaryButtonColors(),
                    border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = metrics.horizontalPadding, bottom = 36.dp)
                ) {
                    Text(
                        when (skip.kind) {
                            "intro" -> "Skip Intro"
                            "recap" -> "Skip Recap"
                            else -> "Skip Credits"
                        },
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        AnimatedVisibility(visible = hudVisible && state.error == null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.78f),
                            0.25f to Color.Transparent,
                            0.65f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.90f)
                        )
                    )
                    .padding(horizontal = metrics.horizontalPadding, vertical = 24.dp)
            ) {
                Row(
                    modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        val title = state.titleData?.row?.title ?: "Playing"
                        val ep = if (state.season != null && state.episode != null) " · S${state.season} E${state.episode}" else ""
                        Text(title + ep, color = Color.White, fontSize = if (metrics.isCompact) 18.sp else 24.sp, fontWeight = FontWeight.Bold)
                        val res = if (state.runtime.videoHeight > 0) "${state.runtime.videoHeight}p" else activeSource?.qualityLabel.orEmpty()
                        val subMeta = listOfNotNull(activeSource?.label, res.takeIf { it.isNotBlank() }).joinToString(" · ")
                        Text(subMeta, color = ZenflixColors.Secondary, fontSize = 13.sp)
                    }
                    if (state.runtime.durationMs > 0L) {
                        val rem = ((state.runtime.durationMs - state.runtime.positionMs) / state.runtime.playbackSpeed).toLong()
                        val endsAt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + rem))
                        BadgePill("Ends $endsAt", containerColor = Color(0xFF0A0F1A).copy(alpha = 0.78f))
                    }
                }

                val hasMultipleAudio = state.runtime.audioTracks.size > 1
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    // Floating Options Drawer ABOVE progress & transport bar so bottom buttons never jump
                    if (activeDrawer != 0) {
                        val drawerTitle = when (activeDrawer) {
                            4 -> "Video Quality"
                            1 -> "Playback Servers (${state.sources.size})"
                            2 -> if (hasMultipleAudio) "Audio & Subtitles" else "Subtitles"
                            else -> "Speed & Aspect Ratio"
                        }
                        val drawerBackModifier = Modifier.onPreviewKeyEvent { ev ->
                            if (ev.nativeKeyEvent.action == KeyEvent.ACTION_DOWN &&
                                ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN
                            ) {
                                focusDrawerTrigger(activeDrawer)
                                true
                            } else false
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp)
                                .zenflixGlass(
                                    shape = RoundedCornerShape(16.dp),
                                    alpha = 0.88f,
                                    borderAlphaTop = 0.26f,
                                    borderAlphaBottom = 0.08f
                                )
                                .padding(vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = drawerTitle,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                OutlinedButton(
                                    onClick = { closeDrawerAndRestoreFocus(activeDrawer) },
                                    colors = tvGlassButtonColors(),
                                    border = tvGlassButtonBorder(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Close", fontSize = 12.sp)
                                }
                            }

                            CompositionLocalProvider(LocalBringIntoViewSpec provides TvViewportBringIntoViewSpec) {
                                when (activeDrawer) {
                                    4 -> {
                                        LazyRow(
                                            modifier = Modifier.focusGroup().then(drawerBackModifier),
                                            contentPadding = PaddingValues(horizontal = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            item {
                                                TvGlassChip(
                                                    label = if (state.runtime.videoHeight > 0) "Auto (${state.runtime.videoHeight}p)" else "Auto",
                                                    selected = state.runtime.isAutoQuality,
                                                    onClick = { onSelectQuality(null); closeDrawerAndRestoreFocus(4) },
                                                    modifier = Modifier.focusRequester(drawerFirstFocus)
                                                )
                                            }
                                            items(state.runtime.videoQualities) { q ->
                                                TvGlassChip(
                                                    label = q.label,
                                                    selected = !state.runtime.isAutoQuality && q.isSelected,
                                                    onClick = { onSelectQuality(q); closeDrawerAndRestoreFocus(4) }
                                                )
                                            }
                                            items(
                                                if (activeSource?.providerId == "beamcube" && state.runtime.videoQualities.size <= 1) {
                                                    state.sources.filter { it.providerId == "beamcube" && it.id != activeSource.id }
                                                } else emptyList(),
                                                key = { it.id }
                                            ) { src ->
                                                TvGlassChip(
                                                    label = src.qualityLabel.ifBlank { src.label },
                                                    selected = false,
                                                    onClick = { onSelectSource(src); closeDrawerAndRestoreFocus(4) }
                                                )
                                            }
                                        }
                                    }
                                    1 -> {
                                        val hasSub = remember(state.sources) { state.sources.any { it.lang.equals("sub", true) || it.lang == "multi" } }
                                        val hasDub = remember(state.sources) { state.sources.any { it.lang.equals("dub", true) || it.lang == "multi" } }
                                        val showAudioFilter = hasSub && hasDub
                                        var audioFilter by remember(showAudioFilter) { mutableStateOf("all") }
                                        val filteredSources = remember(state.sources, audioFilter, showAudioFilter) {
                                            if (!showAudioFilter) state.sources
                                            else when (audioFilter) {
                                                "sub" -> state.sources.filter { it.lang.equals("sub", true) || it.lang == "multi" || it.lang == null }
                                                "dub" -> state.sources.filter { it.lang.equals("dub", true) || it.lang == "multi" }
                                                else -> state.sources
                                            }
                                        }
                                        if (showAudioFilter) {
                                            LazyRow(
                                                modifier = Modifier.focusGroup().padding(bottom = 8.dp),
                                                contentPadding = PaddingValues(horizontal = 18.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                items(listOf("all" to "All", "sub" to "Sub", "dub" to "Dub")) { (key, title) ->
                                                    TvGlassChip(
                                                        label = title,
                                                        selected = audioFilter == key,
                                                        onClick = { audioFilter = key }
                                                    )
                                                }
                                            }
                                        }
                                        LazyRow(
                                            modifier = Modifier.focusGroup().then(drawerBackModifier),
                                            contentPadding = PaddingValues(horizontal = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(filteredSources.indices.toList(), key = { filteredSources[it].id }) { idx ->
                                                val src = filteredSources[idx]
                                                val audioTag = when (src.lang?.lowercase()) {
                                                    "sub" -> "SUB"
                                                    "dub" -> "DUB"
                                                    "multi" -> "MULTI"
                                                    else -> null
                                                }
                                                val qTag = src.qualityLabel.takeIf { it.isNotBlank() && !src.label.contains(it, true) }
                                                val suffix = listOfNotNull(audioTag, qTag).joinToString(" · ")
                                                val chipLabel = if (suffix.isNotBlank()) "${src.label} ($suffix)" else src.label
                                                TvGlassChip(
                                                    label = chipLabel,
                                                    selected = src.id == activeSource?.id,
                                                    onClick = { onSelectSource(src); closeDrawerAndRestoreFocus(1) },
                                                    modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                                )
                                            }
                                        }
                                    }
                                    2 -> {
                                        val hasAudio = state.runtime.audioTracks.size > 1
                                        if (hasAudio) {
                                            Text(
                                                "Audio",
                                                color = ZenflixColors.OnSurfaceMuted,
                                                fontSize = 12.sp,
                                                modifier = Modifier.padding(horizontal = 18.dp)
                                            )
                                            LazyRow(
                                                modifier = Modifier.focusGroup(),
                                                contentPadding = PaddingValues(horizontal = 18.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                items(state.runtime.audioTracks.indices.toList()) { idx ->
                                                    val a = state.runtime.audioTracks[idx]
                                                    TvGlassChip(
                                                        label = "Audio: ${a.label}",
                                                        selected = a.isSelected,
                                                        onClick = { onSelectAudio(a) },
                                                        modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            "Subtitles",
                                            color = ZenflixColors.OnSurfaceMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 18.dp)
                                        )
                                        LazyRow(
                                            modifier = Modifier.focusGroup().then(drawerBackModifier),
                                            contentPadding = PaddingValues(horizontal = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            item {
                                                TvGlassChip(
                                                    label = "Subs: Off",
                                                    selected = state.selectedPrimarySub == null,
                                                    onClick = { onSelectSubtitle(null) },
                                                    modifier = if (!hasAudio) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                                )
                                            }
                                            items(state.subtitles.take(20)) { sub ->
                                                TvGlassChip(
                                                    label = "${sub.label}${if (sub.sdh) " (SDH)" else ""}",
                                                    selected = state.selectedPrimarySub?.src == sub.src,
                                                    onClick = { onSelectSubtitle(sub) }
                                                )
                                            }
                                        }
                                    }
                                    3 -> {
                                        Text(
                                            "Playback Speed",
                                            color = ZenflixColors.OnSurfaceMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 18.dp)
                                        )
                                        LazyRow(
                                            modifier = Modifier.focusGroup(),
                                            contentPadding = PaddingValues(horizontal = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            val speeds = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
                                            items(speeds.indices.toList()) { idx ->
                                                val spd = speeds[idx]
                                                TvGlassChip(
                                                    label = "${spd}x",
                                                    selected = state.runtime.playbackSpeed == spd,
                                                    onClick = { onSelectSpeed(spd) },
                                                    modifier = if (idx == 0) Modifier.focusRequester(drawerFirstFocus) else Modifier
                                                )
                                            }
                                        }
                                        Text(
                                            "Aspect Ratio",
                                            color = ZenflixColors.OnSurfaceMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(horizontal = 18.dp)
                                        )
                                        LazyRow(
                                            modifier = Modifier.focusGroup().then(drawerBackModifier),
                                            contentPadding = PaddingValues(horizontal = 18.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(AspectMode.entries) { mode ->
                                                TvGlassChip(
                                                    label = mode.label,
                                                    selected = state.runtime.aspectMode == mode,
                                                    onClick = { onSelectAspect(mode) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val dur = state.runtime.durationMs.coerceAtLeast(1L)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${formatTimeMs(state.runtime.positionMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 12.sp else 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        state.runtime.activeSkip?.let { skip ->
                            Button(
                                onClick = onSkipActive,
                                colors = tvPrimaryButtonColors(),
                                border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White)))
                            ) {
                                Text(if (skip.kind == "intro") "Skip Intro" else "Skip Credits", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                    ) {
                        LinearProgressIndicator(
                            progress = { (state.runtime.bufferedMs.toFloat() / dur).coerceIn(0f, 1f) },
                            color = Color.White.copy(alpha = 0.30f),
                            trackColor = Color.White.copy(alpha = 0.14f),
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                        LinearProgressIndicator(
                            progress = { (state.runtime.positionMs.toFloat() / dur).coerceIn(0f, 1f) },
                            color = ZenflixColors.Primary,
                            trackColor = Color.Transparent,
                            gapSize = 0.dp,
                            drawStopIndicator = {},
                            modifier = Modifier.fillMaxWidth().height(6.dp)
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    val selectedQ = state.runtime.videoQualities.firstOrNull { it.isSelected }
                    val qualityBtnLabel = when {
                        !state.runtime.isAutoQuality && selectedQ != null -> selectedQ.label
                        state.runtime.videoHeight > 0 -> "Auto (${state.runtime.videoHeight}p)"
                        else -> "Quality"
                    }
                    val btnPad = PaddingValues(
                        horizontal = if (metrics.isCompact) 10.dp else 11.dp,
                        vertical = 8.dp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(if (metrics.isCompact) 6.dp else 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onTogglePlayPause,
                            colors = tvPrimaryButtonColors(),
                            border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                            contentPadding = btnPad,
                            modifier = Modifier.focusRequester(playBtnFocus)
                        ) {
                            Icon(
                                if (state.runtime.isPlaying) ZenflixIcons.Pause else ZenflixIcons.Play,
                                contentDescription = "Play/Pause",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onSeekBy(-10_000L)
                                seekFlashSeconds = if (seekFlashSeconds < 0) seekFlashSeconds - 10 else -10
                                seekFlashNonce++
                            },
                            colors = tvGlassButtonColors(),
                            border = tvGlassButtonBorder(),
                            contentPadding = btnPad
                        ) {
                            Icon(ZenflixIcons.Rewind, contentDescription = "Rewind 10s", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("-10s", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OutlinedButton(
                            onClick = {
                                onSeekBy(10_000L)
                                seekFlashSeconds = if (seekFlashSeconds > 0) seekFlashSeconds + 10 else 10
                                seekFlashNonce++
                            },
                            colors = tvGlassButtonColors(),
                            border = tvGlassButtonBorder(),
                            contentPadding = btnPad
                        ) {
                            Icon(ZenflixIcons.FastForward, contentDescription = "Forward 10s", modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("+10s", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OutlinedButton(
                            onClick = { activeDrawer = if (activeDrawer == 4) 0 else 4 },
                            colors = tvGlassButtonColors(activeDrawer == 4),
                            border = tvGlassButtonBorder(activeDrawer == 4),
                            contentPadding = btnPad,
                            modifier = Modifier.focusRequester(qualityBtnFocus)
                        ) {
                            Icon(ZenflixIcons.HighDefinition, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(qualityBtnLabel, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OutlinedButton(
                            onClick = { activeDrawer = if (activeDrawer == 1) 0 else 1 },
                            colors = tvGlassButtonColors(activeDrawer == 1),
                            border = tvGlassButtonBorder(activeDrawer == 1),
                            contentPadding = btnPad,
                            modifier = Modifier.focusRequester(sourcesBtnFocus)
                        ) {
                            Icon(ZenflixIcons.Server, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Sources", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OutlinedButton(
                            onClick = { activeDrawer = if (activeDrawer == 2) 0 else 2 },
                            colors = tvGlassButtonColors(activeDrawer == 2),
                            border = tvGlassButtonBorder(activeDrawer == 2),
                            contentPadding = btnPad,
                            modifier = Modifier.focusRequester(audioSubsBtnFocus)
                        ) {
                            Icon(ZenflixIcons.Subtitles, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (hasMultipleAudio) "Audio & Subs" else "Subtitles", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        OutlinedButton(
                            onClick = { activeDrawer = if (activeDrawer == 3) 0 else 3 },
                            colors = tvGlassButtonColors(activeDrawer == 3),
                            border = tvGlassButtonBorder(activeDrawer == 3),
                            contentPadding = btnPad,
                            modifier = Modifier.focusRequester(speedBtnFocus)
                        ) {
                            Icon(ZenflixIcons.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("${state.runtime.playbackSpeed}x", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                        if (state.nextEpisode != null) {
                            Button(
                                onClick = onNextEpisode,
                                colors = tvPrimaryButtonColors(containerColor = ZenflixColors.SurfaceElevated),
                                border = ButtonDefaults.border(
                                    border = Border(BorderStroke(1.dp, Color.White.copy(alpha = 0.28f))),
                                    focusedBorder = Border(BorderStroke(2.dp, Color.White))
                                ),
                                contentPadding = btnPad
                            ) {
                                Icon(ZenflixIcons.SkipNext, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Next Ep", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        OutlinedButton(
                            onClick = onBack,
                            colors = tvGlassButtonColors(),
                            border = tvGlassButtonBorder(),
                            contentPadding = btnPad
                        ) {
                            Icon(ZenflixIcons.ArrowBack, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Exit", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // D-pad Focusable Error Overlay
        state.error?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(ZenflixColors.Surface, RoundedCornerShape(14.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(err, color = Color.White, fontSize = 16.sp)
                Row(
                    modifier = Modifier.focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Button(
                        onClick = onRetryLoad,
                        colors = tvPrimaryButtonColors(),
                        border = ButtonDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                        modifier = Modifier.focusRequester(errorRetryFocus)
                    ) {
                        Text("Retry", fontWeight = FontWeight.Bold)
                    }
                    if (state.sources.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { hudVisible = true; activeDrawer = 1 },
                            colors = tvGlassButtonColors(),
                            border = tvGlassButtonBorder()
                        ) {
                            Text("Switch Source")
                        }
                    }
                    OutlinedButton(
                        onClick = onBack,
                        colors = tvGlassButtonColors(),
                        border = tvGlassButtonBorder()
                    ) {
                        Text("Exit")
                    }
                }
            }
        }
    }
}
