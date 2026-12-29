@file:kotlin.OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.zenflix.tv.ui

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.FilterChip
import androidx.tv.material3.Icon
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.network.ImageUrlResolver
import com.zenflix.core.player.AudioTrackOption
import com.zenflix.core.player.EmbedWebViewFactory
import com.zenflix.core.player.ResolvedPlayableSource
import com.zenflix.core.player.SourceKind
import com.zenflix.core.player.VideoQualityOption
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.DualSubtitleOverlay
import com.zenflix.core.ui.components.formatDurationMinutes
import com.zenflix.core.ui.components.formatTimeMs
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.DetailUiState
import com.zenflix.core.ui.vm.DetailViewModel
import com.zenflix.core.ui.vm.PlayerScreenUiState
import com.zenflix.core.ui.vm.PlayerViewModel
import kotlinx.coroutines.delay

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

@OptIn(ExperimentalTvMaterial3Api::class)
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
                Button(onClick = onRetry, modifier = Modifier.focusRequester(retryFocus)) { Text("Retry") }
                OutlinedButton(onClick = onBack) { Text("Back") }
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item(key = "tv_detail_hero") {
            LaunchedEffect(bundle.data.id) {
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
                        .background(Brush.horizontalGradient(0f to ZenflixColors.Background, 0.8f to Color.Transparent))
                )
                Box(
                    Modifier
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
                            contentDescription = card.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .height(if (metrics.isCompact) 54.dp else 74.dp)
                                .width(if (metrics.isCompact) 210.dp else 280.dp)
                        )
                    } else {
                        Text(
                            card.title,
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 24.sp else 32.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (card.year > 0) Text("${card.year}", color = ZenflixColors.OnSurfaceMuted)
                        if (card.runtimeMinutes > 0 && !card.isSeries) Text(formatDurationMinutes(card.runtimeMinutes), color = ZenflixColors.OnSurfaceMuted)
                        card.rating?.let { BadgePill("★ %.1f".format(it), textColor = ZenflixColors.Gold) }
                        if (card.isUhd) BadgePill("4K", textColor = ZenflixColors.Secondary)
                    }
                    Spacer(Modifier.height(8.dp))
                    if (data.story.isNotBlank()) {
                        Text(data.story, color = ZenflixColors.OnSurface, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { onPlay(titleId, state.smartPlay.season, state.smartPlay.episode) },
                            colors = ButtonDefaults.colors(containerColor = accent, contentColor = Color.Black),
                            modifier = Modifier.focusRequester(playFocus)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(state.smartPlay.buttonLabel, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onToggleLibrary) {
                            Icon(
                                if (state.libraryEntry != null) Icons.Filled.Check else Icons.Filled.BookmarkAdd,
                                contentDescription = null
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(state.libraryEntry?.folder?.label ?: "Add to Library")
                        }
                        OutlinedButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Back")
                        }
                    }
                }
            }
        }

        if (data.seasons.isNotEmpty() && currentSeason != null) {
            item(key = "tv_seasons") {
                Column(Modifier.padding(top = 12.dp)) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        items(data.seasons, key = { it.number }) { s ->
                            FilterChip(
                                selected = s.number == currentSeason.number,
                                onClick = { onSelectSeason(s.number) },
                                content = { Text("Season ${s.number}") }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.focusGroup()
                    ) {
                        items(currentSeason.eps, key = { "${currentSeason.number}_${it.number}" }) { ep ->
                            val epKey = "s${currentSeason.number}e${ep.number}"
                            val prog = state.progressMap[epKey]
                            Card(
                                onClick = { onPlay(titleId, currentSeason.number, ep.number) },
                                scale = CardDefaults.scale(focusedScale = 1.06f),
                                border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                                colors = CardDefaults.colors(containerColor = ZenflixColors.SurfaceCard),
                                modifier = Modifier.width(if (metrics.isCompact) 196.dp else 230.dp)
                            ) {
                                Column {
                                    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
                                        AsyncImage(
                                            model = ImageUrlResolver.resolveBackdrop(ep.still, 480) ?: backdropUrl,
                                            contentDescription = ep.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        if (prog != null && prog.progressFraction > 0f) {
                                            LinearProgressIndicator(
                                                progress = { prog.progressFraction },
                                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(4.dp)
                                            )
                                        }
                                    }
                                    Column(Modifier.padding(10.dp)) {
                                        Text(
                                            "E${ep.number} · ${ep.title.ifBlank { "Episode ${ep.number}" }}",
                                            color = Color.White,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (ep.overview.isNotBlank()) {
                                            Text(ep.overview, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (bundle.similar.isNotEmpty()) {
            item(key = "tv_similar") {
                Column(Modifier.padding(top = 20.dp)) {
                    Text(
                        "More Like This",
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
                        items(bundle.similar, key = { it.id }) { sim ->
                            TvFocusPosterCard(card = sim, widthDp = metrics.posterWidth, onClick = { onOpenTitle(sim.id) })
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
    val errorRetryFocus = remember { FocusRequester() }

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
                                activeDrawer = 0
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
                    .padding(bottom = if (hudVisible) 110.dp else 0.dp)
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
                        imageVector = if (isForward) Icons.Filled.FastForward else Icons.Filled.FastRewind,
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
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = metrics.horizontalPadding, bottom = 36.dp)
                ) {
                    Text(
                        when (skip.kind) {
                            "intro" -> "Skip Intro"
                            "recap" -> "Skip Recap"
                            else -> "Skip Credits"
                        }
                    )
                }
            }
        }

        AnimatedVisibility(visible = hudVisible && state.error == null, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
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
                        Text(title + ep, color = Color.White, fontSize = if (metrics.isCompact) 18.sp else 22.sp, fontWeight = FontWeight.Bold)
                        val res = if (state.runtime.videoHeight > 0) "${state.runtime.videoHeight}p" else activeSource?.qualityLabel.orEmpty()
                        val subMeta = listOfNotNull(activeSource?.label, res.takeIf { it.isNotBlank() }).joinToString(" · ")
                        Text(subMeta, color = ZenflixColors.Secondary, fontSize = 13.sp)
                    }
                    if (state.runtime.durationMs > 0L) {
                        val rem = ((state.runtime.durationMs - state.runtime.positionMs) / state.runtime.playbackSpeed).toLong()
                        val endsAt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + rem))
                        BadgePill("Ends $endsAt", containerColor = Color.Black.copy(alpha = 0.65f))
                    }
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    val dur = state.runtime.durationMs.coerceAtLeast(1L)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${formatTimeMs(state.runtime.positionMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                            color = Color.White,
                            fontSize = if (metrics.isCompact) 12.sp else 14.sp
                        )
                        state.runtime.activeSkip?.let { skip ->
                            Button(onClick = onSkipActive) {
                                Text(if (skip.kind == "intro") "Skip Intro" else "Skip Credits")
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth()) {
                        LinearProgressIndicator(
                            progress = { (state.runtime.bufferedMs.toFloat() / dur).coerceIn(0f, 1f) },
                            color = Color.White.copy(alpha = 0.30f),
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                        LinearProgressIndicator(
                            progress = { (state.runtime.positionMs.toFloat() / dur).coerceIn(0f, 1f) },
                            trackColor = Color.Transparent,
                            modifier = Modifier.fillMaxWidth().height(5.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    val selectedQ = state.runtime.videoQualities.firstOrNull { it.isSelected }
                    val qualityBtnLabel = when {
                        !state.runtime.isAutoQuality && selectedQ != null -> selectedQ.label
                        state.runtime.videoHeight > 0 -> "Auto (${state.runtime.videoHeight}p)"
                        else -> "Quality"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = onTogglePlayPause,
                            modifier = Modifier.focusRequester(playBtnFocus)
                        ) {
                            Icon(
                                if (state.runtime.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = "Play/Pause"
                            )
                        }
                        OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 4) 0 else 4 }) { Text(qualityBtnLabel) }
                        OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 1) 0 else 1 }) { Text("Sources") }
                        OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 2) 0 else 2 }) { Text("Audio & Subs") }
                        OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 3) 0 else 3 }) { Text("${state.runtime.playbackSpeed}x") }
                        if (state.nextEpisode != null) {
                            Button(onClick = onNextEpisode) { Text("Next Ep") }
                        }
                        OutlinedButton(onClick = onBack) { Text("Exit") }
                    }

                    // Inline D-pad Options Drawer
                    when (activeDrawer) {
                        4 -> {
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                modifier = Modifier.focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                item {
                                    FilterChip(
                                        selected = state.runtime.isAutoQuality,
                                        onClick = { onSelectQuality(null); activeDrawer = 0 },
                                        content = {
                                            Text(
                                                if (state.runtime.videoHeight > 0) "Auto (${state.runtime.videoHeight}p)"
                                                else "Auto"
                                            )
                                        }
                                    )
                                }
                                items(state.runtime.videoQualities) { q ->
                                    FilterChip(
                                        selected = !state.runtime.isAutoQuality && q.isSelected,
                                        onClick = { onSelectQuality(q); activeDrawer = 0 },
                                        content = { Text(q.label) }
                                    )
                                }
                                items(
                                    state.sources.filter { it.kind == SourceKind.NATIVE_HLS && it.id != activeSource?.id },
                                    key = { it.id }
                                ) { src ->
                                    FilterChip(
                                        selected = false,
                                        onClick = { onSelectSource(src); activeDrawer = 0 },
                                        content = { Text(src.label) }
                                    )
                                }
                            }
                        }
                        1 -> {
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                modifier = Modifier.focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.sources, key = { it.id }) { src ->
                                    FilterChip(
                                        selected = src.id == activeSource?.id,
                                        onClick = { onSelectSource(src); activeDrawer = 0 },
                                        content = { Text(src.label) }
                                    )
                                }
                            }
                        }
                        2 -> {
                            Spacer(Modifier.height(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.runtime.audioTracks.isNotEmpty()) {
                                    LazyRow(
                                        modifier = Modifier.focusGroup(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(state.runtime.audioTracks) { a ->
                                            FilterChip(
                                                selected = a.isSelected,
                                                onClick = { onSelectAudio(a) },
                                                content = { Text("Audio: ${a.label}") }
                                            )
                                        }
                                    }
                                }
                                LazyRow(
                                    modifier = Modifier.focusGroup(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    item {
                                        FilterChip(
                                            selected = state.selectedPrimarySub == null,
                                            onClick = { onSelectSubtitle(null) },
                                            content = { Text("Subs: Off") }
                                        )
                                    }
                                    items(state.subtitles.take(20)) { sub ->
                                        FilterChip(
                                            selected = state.selectedPrimarySub?.src == sub.src,
                                            onClick = { onSelectSubtitle(sub) },
                                            content = { Text("${sub.label}${if (sub.sdh) " (SDH)" else ""}") }
                                        )
                                    }
                                }
                            }
                        }
                        3 -> {
                            Spacer(Modifier.height(10.dp))
                            LazyRow(
                                modifier = Modifier.focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                                    FilterChip(
                                        selected = state.runtime.playbackSpeed == spd,
                                        onClick = { onSelectSpeed(spd) },
                                        content = { Text("${spd}x") }
                                    )
                                }
                                items(AspectMode.entries) { mode ->
                                    FilterChip(
                                        selected = state.runtime.aspectMode == mode,
                                        onClick = { onSelectAspect(mode) },
                                        content = { Text(mode.label) }
                                    )
                                }
                            }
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
                    Button(onClick = onRetryLoad, modifier = Modifier.focusRequester(errorRetryFocus)) {
                        Text("Retry")
                    }
                    if (state.sources.isNotEmpty()) {
                        OutlinedButton(onClick = { hudVisible = true; activeDrawer = 1 }) {
                            Text("Switch Source")
                        }
                    }
                    OutlinedButton(onClick = onBack) {
                        Text("Exit")
                    }
                }
            }
        }
    }
}
