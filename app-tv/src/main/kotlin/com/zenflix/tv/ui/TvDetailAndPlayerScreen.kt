@file:kotlin.OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.zenflix.tv.ui

import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.zenflix.core.player.EmbedWebViewFactory
import com.zenflix.core.player.SourceKind
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.DualSubtitleOverlay
import com.zenflix.core.ui.components.formatDurationMinutes
import com.zenflix.core.ui.components.formatTimeMs
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.parseHexColorOrDefault
import com.zenflix.core.ui.vm.DetailViewModel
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
    val bundle = state.bundle

    if (state.isLoading && bundle == null) {
        Box(Modifier.fillMaxSize().background(ZenflixColors.Background), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    if (bundle == null) {
        Box(Modifier.fillMaxSize().background(ZenflixColors.Background), contentAlignment = Alignment.Center) {
            Button(onClick = vm::load) { Text("Retry") }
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

    LaunchedEffect(bundle.data.id) {
        runCatching { playFocus.requestFocus() }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(ZenflixColors.Background),
        contentPadding = PaddingValues(bottom = 40.dp)
    ) {
        item(key = "tv_detail_hero") {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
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
                        .padding(horizontal = 48.dp, vertical = 20.dp)
                        .width(600.dp)
                ) {
                    if (logoUrl != null) {
                        AsyncImage(
                            model = logoUrl,
                            contentDescription = card.title,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(74.dp).width(280.dp)
                        )
                    } else {
                        Text(card.title, color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { onPlay(vm.titleId, state.smartPlay.season, state.smartPlay.episode) },
                            colors = ButtonDefaults.colors(containerColor = accent, contentColor = Color.Black),
                            modifier = Modifier.focusRequester(playFocus)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(state.smartPlay.buttonLabel, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = {
                            val nextFolder = if (state.libraryEntry == null) LibraryFolder.PLAN else null
                            vm.setLibraryFolder(nextFolder)
                        }) {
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
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(data.seasons) { s ->
                            FilterChip(
                                selected = s.number == currentSeason.number,
                                onClick = { vm.selectSeason(s.number) },
                                content = { Text("Season ${s.number}") }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(currentSeason.eps.take(100), key = { "${currentSeason.number}_${it.number}" }) { ep ->
                            val epKey = "s${currentSeason.number}e${ep.number}"
                            val prog = state.progressMap[epKey]
                            Card(
                                onClick = { onPlay(vm.titleId, currentSeason.number, ep.number) },
                                scale = CardDefaults.scale(focusedScale = 1.06f),
                                border = CardDefaults.border(focusedBorder = Border(BorderStroke(2.dp, Color.White))),
                                colors = CardDefaults.colors(containerColor = ZenflixColors.SurfaceCard),
                                modifier = Modifier.width(230.dp)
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
                        modifier = Modifier.padding(horizontal = 48.dp, vertical = 10.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 48.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(bundle.similar, key = { it.id }) { sim ->
                            TvFocusPosterCard(card = sim, onClick = { onOpenTitle(sim.id) })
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
    var hudVisible by remember { mutableStateOf(true) }
    var activeDrawer by remember { mutableIntStateOf(0) } // 0=none, 1=sources, 2=audio&subs, 3=speed/aspect
    val rootFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        onDispose { vm.persistProgressOnExit() }
    }

    LaunchedEffect(hudVisible) {
        if (hudVisible) {
            runCatching { playBtnFocus.requestFocus() }
        } else {
            runCatching { rootFocus.requestFocus() }
        }
    }

    LaunchedEffect(hudVisible, activeDrawer, state.runtime.isPlaying) {
        if (hudVisible && activeDrawer == 0 && state.runtime.isPlaying) {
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
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_BACK -> {
                        when {
                            activeDrawer != 0 -> {
                                activeDrawer = 0
                                true
                            }
                            hudVisible -> {
                                hudVisible = false
                                true
                            }
                            else -> {
                                onBack()
                                true
                            }
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        vm.playerController.togglePlayPause()
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        vm.playerController.seekBy(-10_000L)
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        vm.playerController.seekBy(10_000L)
                        hudVisible = true
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (!hudVisible) {
                            vm.playerController.togglePlayPause()
                            hudVisible = true
                            true
                        } else {
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!hudVisible) {
                            vm.playerController.seekBy(-10_000L)
                            hudVisible = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!hudVisible) {
                            vm.playerController.seekBy(10_000L)
                            hudVisible = true
                            true
                        } else false
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_MENU -> {
                        if (!hudVisible) {
                            hudVisible = true
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        if (activeSource?.kind == SourceKind.EMBED_WEB) {
            var extractingOverlay by remember(activeSource.id) { mutableStateOf(true) }
            LaunchedEffect(activeSource.id) {
                delay(5_500L)
                extractingOverlay = false
            }
            AndroidView(
                factory = { ctx ->
                    EmbedWebViewFactory.createEmbedPlayerView(ctx, activeSource.url) { m3u8 ->
                        vm.promoteSniffedStream(m3u8)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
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
                modifier = Modifier.fillMaxSize()
            )

            DualSubtitleOverlay(
                primaryText = state.runtime.primaryCueText,
                secondaryText = state.runtime.secondaryCueText,
                style = state.captionStyle,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        if (state.isResolving || state.runtime.isBuffering) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        }

        // Skip Intro / Credits button on TV
        state.runtime.activeSkip?.let { skip ->
            Button(
                onClick = { vm.playerController.skipActiveSegment() },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 48.dp, bottom = 100.dp)
            ) {
                Text(if (skip.kind == "intro") "Skip Intro" else "Skip Credits")
            }
        }

        AnimatedVisibility(visible = hudVisible, enter = fadeIn(), exit = fadeOut()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 48.dp, vertical = 28.dp)
            ) {
                Column(Modifier.align(Alignment.TopStart)) {
                    val title = state.titleData?.row?.title ?: "Playing"
                    val ep = if (state.season != null && state.episode != null) " · S${state.season} E${state.episode}" else ""
                    Text(title + ep, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(activeSource?.label.orEmpty(), color = ZenflixColors.Secondary, fontSize = 13.sp)
                }

                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    val dur = state.runtime.durationMs.coerceAtLeast(1L)
                    LinearProgressIndicator(
                        progress = { (state.runtime.positionMs.toFloat() / dur).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(5.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${formatTimeMs(state.runtime.positionMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                            color = Color.White,
                            fontSize = 14.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { vm.playerController.togglePlayPause() },
                                modifier = Modifier.focusRequester(playBtnFocus)
                            ) {
                                Icon(
                                    if (state.runtime.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Play/Pause"
                                )
                            }
                            OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 1) 0 else 1 }) { Text("Sources") }
                            OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 2) 0 else 2 }) { Text("Audio & Subs") }
                            OutlinedButton(onClick = { activeDrawer = if (activeDrawer == 3) 0 else 3 }) { Text("${state.runtime.playbackSpeed}x") }
                            if (state.nextEpisode != null) {
                                Button(onClick = { vm.playNextEpisodeIfAvailable() }) { Text("Next Ep") }
                            }
                            OutlinedButton(onClick = onBack) { Text("Exit") }
                        }
                    }

                    // Inline D-pad Options Drawer
                    when (activeDrawer) {
                        1 -> {
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(state.sources, key = { it.id }) { src ->
                                    FilterChip(
                                        selected = src.id == activeSource?.id,
                                        onClick = { vm.selectSource(src); activeDrawer = 0 },
                                        content = { Text(src.label) }
                                    )
                                }
                            }
                        }
                        2 -> {
                            Spacer(Modifier.height(10.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (state.runtime.audioTracks.isNotEmpty()) {
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(state.runtime.audioTracks) { a ->
                                            FilterChip(
                                                selected = a.isSelected,
                                                onClick = { vm.selectAudioTrack(a) },
                                                content = { Text("Audio: ${a.label}") }
                                            )
                                        }
                                    }
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    item {
                                        FilterChip(
                                            selected = state.selectedPrimarySub == null,
                                            onClick = { vm.selectPrimarySubtitle(null) },
                                            content = { Text("Subs: Off") }
                                        )
                                    }
                                    items(state.subtitles.take(20)) { sub ->
                                        FilterChip(
                                            selected = state.selectedPrimarySub?.src == sub.src,
                                            onClick = { vm.selectPrimarySubtitle(sub) },
                                            content = { Text("${sub.label}${if (sub.sdh) " (SDH)" else ""}") }
                                        )
                                    }
                                }
                            }
                        }
                        3 -> {
                            Spacer(Modifier.height(10.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                                    FilterChip(
                                        selected = state.runtime.playbackSpeed == spd,
                                        onClick = { vm.setSpeed(spd) },
                                        content = { Text("${spd}x") }
                                    )
                                }
                                items(AspectMode.entries) { mode ->
                                    FilterChip(
                                        selected = state.runtime.aspectMode == mode,
                                        onClick = { vm.setAspectMode(mode) },
                                        content = { Text(mode.label) }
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
