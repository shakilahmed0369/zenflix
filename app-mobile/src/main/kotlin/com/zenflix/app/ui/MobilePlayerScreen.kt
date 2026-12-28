package com.zenflix.app.ui

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.zenflix.core.model.AspectMode
import com.zenflix.core.player.EmbedWebViewFactory
import com.zenflix.core.player.SourceKind
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.DualSubtitleOverlay
import com.zenflix.core.ui.components.formatTimeMs
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.vm.PlayerViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(UnstableApi::class)
@ExperimentalMaterial3Api
@Composable
fun MobilePlayerScreen(
    vm: PlayerViewModel,
    onBack: () -> Unit,
    onEnterPip: () -> Unit
) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity

    var controlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showServersSheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var seekFlashText by remember { mutableStateOf<String?>(null) }
    var sniffedStreamOffer by remember { mutableStateOf<String?>(null) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val localSubLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()?.let { vm.loadLocalSubtitleText(it, "Local file") }
    }

    // Immersive landscape orientation
    DisposableEffect(Unit) {
        val window = activity?.window
        val prevOrientation = activity?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            vm.persistProgressOnExit()
            activity?.requestedOrientation = prevOrientation
            if (window != null) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // Auto-hide controls
    LaunchedEffect(controlsVisible, lastInteractionMs, state.runtime.isPlaying) {
        if (controlsVisible && state.runtime.isPlaying) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFlashText) {
        if (seekFlashText != null) {
            delay(800L)
            seekFlashText = null
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activeSource = state.activeSource

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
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
                        sniffedStreamOffer = m3u8
                        vm.promoteSniffedStream(m3u8)
                    }
                },
                update = { webView ->
                    if (webView.url != activeSource.url) {
                        webView.loadUrl(activeSource.url, mapOf("Referer" to "https://embed.beamcube.top/"))
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Keep embed hidden behind clean loading backdrop while extracting native HLS stream
            if (extractingOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = ZenflixColors.Secondary)
                        Spacer(Modifier.height(12.dp))
                        Text("Securing native stream...", color = Color.White, fontSize = 14.sp)
                    }
                }
            }

            // Compact top bar for Embed fallback
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showServersSheet = true }) {
                        Text(activeSource.label)
                    }
                }
            }
        } else {
            // Native Media3 Video Surface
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
                update = { pv ->
                    pv.resizeMode = resizeMode
                },
                modifier = Modifier.fillMaxSize()
            )

            // Touch Gestures Layer (Tap, Double-Tap Seek, Brightness/Volume Vertical Swipe)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked) {
                        detectTapGestures(
                            onTap = {
                                lastInteractionMs = System.currentTimeMillis()
                                controlsVisible = !controlsVisible
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                lastInteractionMs = System.currentTimeMillis()
                                if (offset.x < size.width / 2f) {
                                    vm.playerController.seekBy(-10_000L)
                                    seekFlashText = "-10s"
                                } else {
                                    vm.playerController.seekBy(10_000L)
                                    seekFlashText = "+10s"
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked) {
                        if (isLocked) return@pointerInput
                        detectDragGestures { change, dragAmount ->
                            val isLeft = change.position.x < size.width / 2f
                            if (kotlin.math.abs(dragAmount.y) > kotlin.math.abs(dragAmount.x)) {
                                if (isLeft && activity != null) {
                                    val lp = activity.window.attributes
                                    val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                    lp.screenBrightness = (cur - dragAmount.y / 600f).coerceIn(0.05f, 1f)
                                    activity.window.attributes = lp
                                } else if (!isLeft) {
                                    val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                                    val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    val delta = if (dragAmount.y < -18f) 1 else if (dragAmount.y > 18f) -1 else 0
                                    if (delta != 0) {
                                        audioManager.setStreamVolume(
                                            AudioManager.STREAM_MUSIC,
                                            (curVol + delta).coerceIn(0, maxVol),
                                            0
                                        )
                                    }
                                }
                            }
                        }
                    }
            )

            // Dual Subtitles Overlay
            DualSubtitleOverlay(
                primaryText = state.runtime.primaryCueText,
                secondaryText = state.runtime.secondaryCueText,
                style = state.captionStyle,
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            // Buffering / Resolving indicator
            if (state.isResolving || state.runtime.isBuffering) {
                CircularProgressIndicator(
                    color = ZenflixColors.Secondary,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Double-Tap Seek Flash
            seekFlashText?.let { txt ->
                Surface(
                    color = Color.Black.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Text(txt, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
                }
            }

            // Skip Intro / Credits Floating Button
            state.runtime.activeSkip?.let { skip ->
                Button(
                    onClick = { vm.playerController.skipActiveSegment() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 24.dp, bottom = 92.dp)
                ) {
                    Text(
                        text = if (skip.kind == "intro") "Skip Intro" else if (skip.kind == "recap") "Skip Recap" else "Skip Credits",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Controls HUD
            AnimatedVisibility(
                visible = controlsVisible,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                if (isLocked) {
                    Box(Modifier.fillMaxSize().padding(20.dp)) {
                        IconButton(
                            onClick = { isLocked = false },
                            modifier = Modifier.align(Alignment.TopStart).background(Color.Black.copy(alpha = 0.6f), CircleShape)
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = "Unlock", tint = ZenflixColors.Secondary)
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.42f))
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        // Top Bar
                        Row(
                            modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onBack) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Column {
                                    val title = state.titleData?.row?.title ?: "Playing"
                                    val ep = if (state.season != null && state.episode != null) " · S${state.season} E${state.episode}" else ""
                                    Text(title + ep, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val res = if (state.runtime.videoHeight > 0) "${state.runtime.videoHeight}p" else activeSource?.qualityLabel.orEmpty()
                                    if (res.isNotBlank()) {
                                        Text(res, color = ZenflixColors.Secondary, fontSize = 11.sp)
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                // Ends at HH:MM
                                if (state.runtime.durationMs > 0L) {
                                    val rem = ((state.runtime.durationMs - state.runtime.positionMs) / state.runtime.playbackSpeed).toLong()
                                    val endsAt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(System.currentTimeMillis() + rem))
                                    BadgePill("Ends $endsAt", containerColor = Color.Black.copy(alpha = 0.6f))
                                }
                                IconButton(onClick = onEnterPip) {
                                    Icon(Icons.Filled.PictureInPictureAlt, contentDescription = "PiP", tint = Color.White)
                                }
                                IconButton(onClick = { isLocked = true }) {
                                    Icon(Icons.Filled.LockOpen, contentDescription = "Lock", tint = Color.White)
                                }
                            }
                        }

                        // Center Playback Controls
                        Row(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { vm.playerController.seekBy(-10_000L) }, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.Filled.FastRewind, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(36.dp))
                            }
                            IconButton(
                                onClick = { vm.playerController.togglePlayPause() },
                                modifier = Modifier.size(64.dp).background(Color.White.copy(alpha = 0.2f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = if (state.runtime.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            IconButton(onClick = { vm.playerController.seekBy(10_000L) }, modifier = Modifier.size(52.dp)) {
                                Icon(Icons.Filled.FastForward, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(36.dp))
                            }
                        }

                        // Bottom Scrub Bar + Action Pills
                        Column(modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                            val dur = state.runtime.durationMs.coerceAtLeast(1L)
                            Slider(
                                value = (state.runtime.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                                onValueChange = { frac ->
                                    lastInteractionMs = System.currentTimeMillis()
                                    vm.playerController.seekTo((frac * dur).toLong())
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${formatTimeMs(state.runtime.positionMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = { showServersSheet = true }) {
                                        Icon(Icons.Filled.Dns, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Sources", color = Color.White, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { showTracksSheet = true }) {
                                        Icon(Icons.Filled.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Audio & Subs", color = Color.White, fontSize = 12.sp)
                                    }
                                    TextButton(onClick = { showSettingsSheet = true }) {
                                        Icon(Icons.Filled.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("${state.runtime.playbackSpeed}x", color = Color.White, fontSize = 12.sp)
                                    }
                                    if (state.nextEpisode != null) {
                                        TextButton(onClick = { vm.playNextEpisodeIfAvailable() }) {
                                            Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp), tint = ZenflixColors.Secondary)
                                            Text("Next Ep", color = ZenflixColors.Secondary, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Error overlay
        state.error?.let { err ->
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(ZenflixColors.Surface, RoundedCornerShape(12.dp))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(err, color = Color.White)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { vm.loadEpisode(state.season, state.episode) }) { Text("Retry") }
                    Button(onClick = { showServersSheet = true }) { Text("Switch Source") }
                }
            }
        }
    }

    // Sources & Servers Sheet
    if (showServersSheet) {
        ModalBottomSheet(onDismissRequest = { showServersSheet = false }, containerColor = ZenflixColors.Surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sources & Servers (Native / Multi-Audio / Sub & Dub)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                LazyColumn(modifier = Modifier.height(260.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.sources, key = { it.id }) { src ->
                        val selected = src.id == activeSource?.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else ZenflixColors.SurfaceElevated)
                                .clickable { vm.selectSource(src); showServersSheet = false }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(src.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(src.kind.name, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                            }
                            if (src.qualityLabel.isNotBlank()) BadgePill(src.qualityLabel, textColor = ZenflixColors.Secondary)
                        }
                    }
                }
            }
        }
    }

    // Audio Dubs, Primary & Secondary Subtitles, Timing Delay & Local File Sheet
    if (showTracksSheet) {
        ModalBottomSheet(onDismissRequest = { showTracksSheet = false }, containerColor = ZenflixColors.Surface) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(340.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.runtime.audioTracks.isNotEmpty()) {
                    item {
                        Text("Audio / Dub Tracks", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.runtime.audioTracks) { track ->
                                FilterChip(
                                    selected = track.isSelected,
                                    onClick = { vm.selectAudioTrack(track) },
                                    label = { Text(track.label) }
                                )
                            }
                        }
                    }
                }

                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Subtitle Timing Offset: ${state.subtitleDelayMs / 1000.0}s", color = Color.White, fontSize = 13.sp)
                        Row {
                            TextButton(onClick = { vm.adjustSubtitleDelay(-500L) }) { Text("-0.5s") }
                            TextButton(onClick = { vm.adjustSubtitleDelay(500L) }) { Text("+0.5s") }
                            TextButton(onClick = { localSubLauncher.launch(arrayOf("*/*")) }) { Text("Load .SRT/.VTT") }
                        }
                    }
                }

                item {
                    Text("Primary Subtitles (${state.subtitles.size})", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold)
                }
                item {
                    FilterChip(
                        selected = state.selectedPrimarySub == null,
                        onClick = { vm.selectPrimarySubtitle(null) },
                        label = { Text("Off") }
                    )
                }
                items(state.subtitles) { track ->
                    val isPrimary = state.selectedPrimarySub?.src == track.src
                    val isSecondary = state.selectedSecondarySub?.src == track.src
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else ZenflixColors.SurfaceElevated)
                            .clickable { vm.selectPrimarySubtitle(track) }
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${track.label}${if (track.sdh) " (SDH)" else ""}",
                            color = Color.White,
                            fontSize = 13.sp
                        )
                        TextButton(onClick = { vm.selectSecondarySubtitle(if (isSecondary) null else track) }) {
                            Text(if (isSecondary) "2nd: ON" else "Set 2nd", fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    // Speed, Quality, Aspect Fit & Bookmarks Sheet
    if (showSettingsSheet) {
        ModalBottomSheet(onDismissRequest = { showSettingsSheet = false }, containerColor = ZenflixColors.Surface) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Playback Speed", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                        FilterChip(selected = state.runtime.playbackSpeed == spd, onClick = { vm.setSpeed(spd) }, label = { Text("${spd}x") })
                    }
                }

                if (state.runtime.videoQualities.isNotEmpty()) {
                    Text("Video Quality", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(selected = state.runtime.isAutoQuality, onClick = { vm.selectVideoQuality(null) }, label = { Text("Auto") })
                        }
                        items(state.runtime.videoQualities) { q ->
                            FilterChip(
                                selected = !state.runtime.isAutoQuality && q.isSelected,
                                onClick = { vm.selectVideoQuality(q) },
                                label = { Text(q.label) }
                            )
                        }
                    }
                }

                Text("Aspect Ratio", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AspectMode.entries) { mode ->
                        FilterChip(selected = state.runtime.aspectMode == mode, onClick = { vm.setAspectMode(mode) }, label = { Text(mode.label) })
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Bookmarks (${state.bookmarks.size})", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = vm::addBookmarkHere) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Here")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.bookmarks, key = { it.id }) { bm ->
                        FilterChip(
                            selected = false,
                            onClick = { vm.playerController.seekTo(bm.positionMs); showSettingsSheet = false },
                            label = { Text(formatTimeMs(bm.positionMs)) }
                        )
                    }
                }
            }
        }
    }
}
