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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.vm.PlayerViewModel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class DragGestureAxis {
    NONE,
    HORIZONTAL_SEEK,
    VERTICAL_BRIGHTNESS,
    VERTICAL_VOLUME
}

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
    var showQualitySheet by remember { mutableStateOf(false) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    // Double-tap seek accumulator state
    var seekFlashSide by remember { mutableIntStateOf(0) } // -1 left, +1 right
    var seekFlashSeconds by remember { mutableIntStateOf(0) }
    var seekFlashNonce by remember { mutableIntStateOf(0) }

    // Horizontal swipe scrub state
    var gestureScrubTargetMs by remember { mutableStateOf<Long?>(null) }
    var gestureScrubDeltaSec by remember { mutableIntStateOf(0) }

    // Slider drag scrub state
    var isSliderScrubbing by remember { mutableStateOf(false) }
    var sliderScrubMs by remember { mutableLongStateOf(0L) }

    // Vertical brightness / volume HUD indicator
    var verticalHudIsBrightness by remember { mutableStateOf(true) }
    var verticalHudFraction by remember { mutableStateOf<Float?>(null) }
    var verticalHudNonce by remember { mutableIntStateOf(0) }

    // Hold-to-2x speed state
    var holdSpeedActive by remember { mutableStateOf(false) }
    var speedBeforeHold by remember { mutableFloatStateOf(1.0f) }

    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val currentPositionMs by rememberUpdatedState(state.runtime.positionMs)
    val currentDurationMs by rememberUpdatedState(state.runtime.durationMs)
    val currentSpeed by rememberUpdatedState(state.runtime.playbackSpeed)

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
    LaunchedEffect(controlsVisible, lastInteractionMs, state.runtime.isPlaying, isSliderScrubbing) {
        if (controlsVisible && state.runtime.isPlaying && !isSliderScrubbing) {
            delay(4_000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFlashNonce) {
        if (seekFlashSide != 0) {
            delay(900L)
            seekFlashSide = 0
            seekFlashSeconds = 0
        }
    }

    LaunchedEffect(verticalHudNonce) {
        if (verticalHudFraction != null) {
            delay(900L)
            verticalHudFraction = null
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
            val embedLoadUrl = remember(activeSource.id, activeSource.url, state.embedStartPositionMs) {
                EmbedWebViewFactory.buildEmbedLoadUrl(activeSource.url, state.embedStartPositionMs)
            }

            key(activeSource.id, embedLoadUrl) {
                AndroidView(
                    factory = { ctx ->
                        EmbedWebViewFactory.createEmbedPlayerView(
                            context = ctx,
                            embedUrl = embedLoadUrl,
                            startPositionMs = state.embedStartPositionMs,
                            customHeaders = activeSource.requestHeaders,
                            onStreamSniffed = { url, referer, isHls ->
                                vm.promoteSniffedStream(url, referer, isHls)
                            },
                            onProgress = { posMs, durMs ->
                                vm.onEmbedProgress(activeSource.id, posMs, durMs)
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
                    modifier = Modifier.zenflixGlass(
                        shape = CircleShape,
                        alpha = 0.65f,
                        baseColor = Color(0xFF0A0F1A)
                    )
                ) {
                    Icon(ZenflixIcons.ArrowBack, contentDescription = "Back", tint = Color.White)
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
                onRelease = { pv ->
                    pv.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            // Touch Gestures Layer:
            // - Single tap: toggle HUD
            // - Double tap left/right: accumulating -10s / +10s seek
            // - Long press: hold-to-2x speed (restores on release)
            // - Horizontal slide: scrub progress smoothly with preview
            // - Vertical slide (left/right): brightness / volume
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked) {
                        detectTapGestures(
                            onPress = {
                                try {
                                    awaitRelease()
                                } finally {
                                    if (holdSpeedActive) {
                                        holdSpeedActive = false
                                        vm.playerController.setSpeed(speedBeforeHold)
                                    }
                                }
                            },
                            onTap = {
                                lastInteractionMs = System.currentTimeMillis()
                                controlsVisible = !controlsVisible
                            },
                            onLongPress = {
                                if (isLocked || currentDurationMs <= 0L) return@detectTapGestures
                                speedBeforeHold = currentSpeed
                                holdSpeedActive = true
                                vm.playerController.setSpeed(2.0f)
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                lastInteractionMs = System.currentTimeMillis()
                                val tappedSide = if (offset.x < size.width / 2f) -1 else 1
                                val stepSec = tappedSide * 10
                                vm.playerController.seekBy(stepSec * 1000L)
                                seekFlashSeconds = if (seekFlashSide == tappedSide) {
                                    seekFlashSeconds + stepSec
                                } else {
                                    stepSec
                                }
                                seekFlashSide = tappedSide
                                seekFlashNonce++
                            }
                        )
                    }
                    .pointerInput(isLocked) {
                        if (isLocked) return@pointerInput
                        var axis = DragGestureAxis.NONE
                        var totalX = 0f
                        var totalY = 0f
                        var dragStartPosMs = 0L
                        var volumePixelAccum = 0f

                        detectDragGestures(
                            onDragStart = {
                                axis = DragGestureAxis.NONE
                                totalX = 0f
                                totalY = 0f
                                dragStartPosMs = currentPositionMs
                                volumePixelAccum = 0f
                            },
                            onDragCancel = {
                                gestureScrubTargetMs = null
                                axis = DragGestureAxis.NONE
                            },
                            onDragEnd = {
                                val target = gestureScrubTargetMs
                                if (axis == DragGestureAxis.HORIZONTAL_SEEK && target != null) {
                                    vm.playerController.seekTo(target)
                                }
                                gestureScrubTargetMs = null
                                axis = DragGestureAxis.NONE
                                lastInteractionMs = System.currentTimeMillis()
                            },
                            onDrag = { change, dragAmount ->
                                totalX += dragAmount.x
                                totalY += dragAmount.y
                                val slop = 18f
                                if (axis == DragGestureAxis.NONE) {
                                    if (kotlin.math.abs(totalX) < slop && kotlin.math.abs(totalY) < slop) {
                                        return@detectDragGestures
                                    }
                                    axis = if (kotlin.math.abs(totalX) > kotlin.math.abs(totalY)) {
                                        DragGestureAxis.HORIZONTAL_SEEK
                                    } else if (change.position.x < size.width / 2f) {
                                        DragGestureAxis.VERTICAL_BRIGHTNESS
                                    } else {
                                        DragGestureAxis.VERTICAL_VOLUME
                                    }
                                }

                                when (axis) {
                                    DragGestureAxis.HORIZONTAL_SEEK -> {
                                        val dur = currentDurationMs
                                        if (dur > 0L) {
                                            val deltaMs = ((totalX / size.width.coerceAtLeast(1)) * 90_000f).toLong()
                                            val target = (dragStartPosMs + deltaMs).coerceIn(0L, dur)
                                            gestureScrubTargetMs = target
                                            gestureScrubDeltaSec = ((target - dragStartPosMs) / 1000L).toInt()
                                        }
                                    }
                                    DragGestureAxis.VERTICAL_BRIGHTNESS -> {
                                        if (activity != null) {
                                            val lp = activity.window.attributes
                                            val cur = if (lp.screenBrightness < 0f) 0.5f else lp.screenBrightness
                                            val next = (cur - dragAmount.y / 600f).coerceIn(0.05f, 1f)
                                            lp.screenBrightness = next
                                            activity.window.attributes = lp
                                            verticalHudIsBrightness = true
                                            verticalHudFraction = next
                                            verticalHudNonce++
                                        }
                                    }
                                    DragGestureAxis.VERTICAL_VOLUME -> {
                                        volumePixelAccum += -dragAmount.y
                                        val stepPx = 42f
                                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        val steps = (volumePixelAccum / stepPx).toInt()
                                        val nextVol = if (steps != 0) {
                                            volumePixelAccum -= steps * stepPx
                                            val nv = (curVol + steps).coerceIn(0, maxVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                                            nv
                                        } else {
                                            curVol
                                        }
                                        verticalHudIsBrightness = false
                                        verticalHudFraction = nextVol.toFloat() / maxVol.toFloat()
                                        verticalHudNonce++
                                    }
                                    DragGestureAxis.NONE -> Unit
                                }
                            }
                        )
                    }
            )

            // Dual Subtitles Overlay (lifted above HUD bar when controls are visible)
            DualSubtitleOverlay(
                primaryText = state.runtime.primaryCueText,
                secondaryText = state.runtime.secondaryCueText,
                style = state.captionStyle,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (controlsVisible && !isLocked) 88.dp else 0.dp)
            )

            // Buffering / Resolving indicator
            if (state.isResolving || state.runtime.isBuffering) {
                CircularProgressIndicator(
                    color = ZenflixColors.Secondary,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Hold-to-2x Speed indicator
            if (holdSpeedActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 24.dp)
                        .zenflixGlass(
                            shape = CircleShape,
                            alpha = 0.72f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(ZenflixIcons.FastForward, contentDescription = null, tint = ZenflixColors.Secondary, modifier = Modifier.size(16.dp))
                        Text("2.0x Speed", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            // Left / Right Double-Tap Seek Flash
            if (seekFlashSide != 0 && seekFlashSeconds != 0) {
                val isForward = seekFlashSide > 0
                val label = if (seekFlashSeconds > 0) "+${seekFlashSeconds}s" else "${seekFlashSeconds}s"
                Box(
                    modifier = Modifier
                        .align(if (isForward) Alignment.CenterEnd else Alignment.CenterStart)
                        .padding(horizontal = 56.dp)
                        .zenflixGlass(
                            shape = CircleShape,
                            alpha = 0.68f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = if (isForward) ZenflixIcons.FastForward else ZenflixIcons.Rewind,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(label, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Horizontal Slide Seek Preview Pill
            gestureScrubTargetMs?.let { targetMs ->
                val signed = if (gestureScrubDeltaSec >= 0) "+${gestureScrubDeltaSec}s" else "${gestureScrubDeltaSec}s"
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .zenflixGlass(
                            shape = RoundedCornerShape(16.dp),
                            alpha = 0.78f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = formatTimeMs(targetMs),
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$signed · Release to seek",
                            color = ZenflixColors.Secondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Brightness / Volume Vertical Slide Pill
            verticalHudFraction?.let { frac ->
                Box(
                    modifier = Modifier
                        .align(if (verticalHudIsBrightness) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 28.dp)
                        .zenflixGlass(
                            shape = RoundedCornerShape(16.dp),
                            alpha = 0.74f,
                            baseColor = Color(0xFF0A0F1A)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (verticalHudIsBrightness) ZenflixIcons.Brightness else ZenflixIcons.Volume,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "${(frac * 100).toInt()}%",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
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
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .zenflixGlass(shape = CircleShape, alpha = 0.65f, baseColor = Color(0xFF0A0F1A))
                        ) {
                            Icon(ZenflixIcons.Lock, contentDescription = "Unlock", tint = ZenflixColors.Secondary)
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
                                    Icon(ZenflixIcons.ArrowBack, contentDescription = "Back", tint = Color.White)
                                }
                                Column {
                                    val title = state.titleData?.row?.title ?: "Playing"
                                    val ep = if (state.season != null && state.episode != null) " · S${state.season} E${state.episode}" else ""
                                    Text(title + ep, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val res = if (state.runtime.videoHeight > 0) "${state.runtime.videoHeight}p" else activeSource?.qualityLabel.orEmpty()
                                    val subMeta = listOfNotNull(
                                        activeSource?.label,
                                        res.takeIf { it.isNotBlank() && !activeSource?.label.orEmpty().contains(it, true) }
                                    ).joinToString(" · ")
                                    if (subMeta.isNotBlank()) {
                                        Text(subMeta, color = ZenflixColors.Secondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                                IconButton(
                                    onClick = {
                                        val entries = AspectMode.entries
                                        val next = entries[(entries.indexOf(state.runtime.aspectMode) + 1) % entries.size]
                                        vm.setAspectMode(next)
                                    }
                                ) {
                                    Icon(ZenflixIcons.AspectRatio, contentDescription = "Aspect Ratio", tint = Color.White)
                                }
                                IconButton(onClick = onEnterPip) {
                                    Icon(ZenflixIcons.PictureInPicture, contentDescription = "PiP", tint = Color.White)
                                }
                                IconButton(onClick = { isLocked = true }) {
                                    Icon(ZenflixIcons.LockOpen, contentDescription = "Lock", tint = Color.White)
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
                                Icon(ZenflixIcons.Rewind, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(36.dp))
                            }
                            IconButton(
                                onClick = { vm.playerController.togglePlayPause() },
                                modifier = Modifier
                                    .size(64.dp)
                                    .zenflixGlass(
                                        shape = CircleShape,
                                        alpha = 0.35f,
                                        borderAlphaTop = 0.32f,
                                        borderAlphaBottom = 0.10f,
                                        baseColor = Color.White
                                    )
                            ) {
                                Icon(
                                    imageVector = if (state.runtime.isPlaying) ZenflixIcons.Pause else ZenflixIcons.Play,
                                    contentDescription = "Play/Pause",
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            IconButton(onClick = { vm.playerController.seekBy(10_000L) }, modifier = Modifier.size(52.dp)) {
                                Icon(ZenflixIcons.FastForward, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(36.dp))
                            }
                        }

                        // Bottom Scrub Bar + Buffered Indicator + Action Pills
                        Column(modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                            val dur = state.runtime.durationMs.coerceAtLeast(1L)
                            val shownPosMs = when {
                                isSliderScrubbing -> sliderScrubMs
                                gestureScrubTargetMs != null -> gestureScrubTargetMs!!
                                else -> state.runtime.positionMs
                            }
                            if (isSliderScrubbing) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp)
                                ) {
                                    Text(
                                        text = "${formatTimeMs(sliderScrubMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                                        color = ZenflixColors.Secondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                            var barWidthPx by remember { mutableIntStateOf(1) }
                            val activeFrac = (shownPosMs.toFloat() / dur).coerceIn(0f, 1f)
                            val bufferedFrac = (state.runtime.bufferedMs.toFloat() / dur).coerceIn(0f, 1f)
                            val trackHeight = if (isSliderScrubbing) 6.dp else 4.dp
                            val thumbSize = if (isSliderScrubbing) 18.dp else 14.dp
                            val density = LocalDensity.current

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .onSizeChanged { barWidthPx = it.width.coerceAtLeast(1) }
                                    .pointerInput(dur) {
                                        detectTapGestures { offset ->
                                            val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                            vm.playerController.seekTo((frac * dur).toLong())
                                            lastInteractionMs = System.currentTimeMillis()
                                        }
                                    }
                                    .pointerInput(dur) {
                                        detectHorizontalDragGestures(
                                            onDragStart = { offset ->
                                                isSliderScrubbing = true
                                                val frac = (offset.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                                sliderScrubMs = (frac * dur).toLong()
                                                lastInteractionMs = System.currentTimeMillis()
                                            },
                                            onHorizontalDrag = { change, _ ->
                                                val frac = (change.position.x / barWidthPx.toFloat()).coerceIn(0f, 1f)
                                                sliderScrubMs = (frac * dur).toLong()
                                                lastInteractionMs = System.currentTimeMillis()
                                            },
                                            onDragEnd = {
                                                if (isSliderScrubbing) {
                                                    vm.playerController.seekTo(sliderScrubMs)
                                                    isSliderScrubbing = false
                                                }
                                                lastInteractionMs = System.currentTimeMillis()
                                            },
                                            onDragCancel = { isSliderScrubbing = false }
                                        )
                                    },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                // Track backdrop
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(trackHeight)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White.copy(alpha = 0.22f))
                                ) {
                                    // Buffered fill
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(bufferedFrac)
                                            .fillMaxHeight()
                                            .background(Color.White.copy(alpha = 0.42f))
                                    )
                                    // Active progress fill
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(activeFrac)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                                // Circular thumb
                                val thumbOffsetDp = with(density) {
                                    ((barWidthPx * activeFrac) - (thumbSize.toPx() / 2f))
                                        .coerceIn(0f, (barWidthPx - thumbSize.toPx()).coerceAtLeast(0f))
                                        .toDp()
                                }
                                Box(
                                    modifier = Modifier
                                        .offset(x = thumbOffsetDp)
                                        .size(thumbSize)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${formatTimeMs(shownPosMs)} / ${formatTimeMs(state.runtime.durationMs)}",
                                    color = Color.White,
                                    fontSize = 12.sp
                                )
                                val selectedQ = state.runtime.videoQualities.firstOrNull { it.isSelected }
                                val qualityBtnLabel = when {
                                    !state.runtime.isAutoQuality && selectedQ != null -> selectedQ.label
                                    state.runtime.videoHeight > 0 -> "Auto (${state.runtime.videoHeight}p)"
                                    else -> "Quality"
                                }
                                val hasMultipleAudio = state.runtime.audioTracks.size > 1
                                val isEmbedSource = activeSource?.kind == SourceKind.EMBED_WEB
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (!isEmbedSource) {
                                        TextButton(onClick = { showQualitySheet = true }) {
                                            Icon(ZenflixIcons.HighDefinition, contentDescription = null, modifier = Modifier.size(16.dp), tint = ZenflixColors.Secondary)
                                            Spacer(Modifier.width(4.dp))
                                            Text(qualityBtnLabel, color = ZenflixColors.Secondary, fontSize = 12.sp)
                                        }
                                    }
                                    TextButton(onClick = { showServersSheet = true }) {
                                        Icon(ZenflixIcons.Server, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("Servers", color = Color.White, fontSize = 12.sp)
                                    }
                                    if (!isEmbedSource || state.subtitles.isNotEmpty() || hasMultipleAudio) {
                                        TextButton(onClick = { showTracksSheet = true }) {
                                            Icon(ZenflixIcons.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (hasMultipleAudio) "Audio & Subs" else "Subtitles", color = Color.White, fontSize = 12.sp)
                                        }
                                    }
                                    TextButton(onClick = { showSettingsSheet = true }) {
                                        Icon(ZenflixIcons.Tune, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color.White)
                                        Spacer(Modifier.width(4.dp))
                                        Text("${state.runtime.playbackSpeed}x", color = Color.White, fontSize = 12.sp)
                                    }
                                    if (state.nextEpisode != null) {
                                        TextButton(onClick = { vm.playNextEpisodeIfAvailable() }) {
                                            Icon(ZenflixIcons.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp), tint = ZenflixColors.Secondary)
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

    // Video Quality / Resolution Sheet
    if (showQualitySheet) {
        val qualitySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQualitySheet = false },
            sheetState = qualitySheetState,
            containerColor = ZenflixColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Video Quality & Resolution", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                val autoLabel = if (state.runtime.videoHeight > 0) {
                    "Auto (Currently ${state.runtime.videoHeight}p)"
                } else {
                    "Auto (Adaptive)"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (state.runtime.isAutoQuality) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else ZenflixColors.SurfaceElevated)
                        .clickable {
                            vm.selectVideoQuality(null)
                            showQualitySheet = false
                        }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(autoLabel, color = Color.White, fontWeight = FontWeight.SemiBold)
                    if (state.runtime.isAutoQuality) BadgePill("ACTIVE", textColor = ZenflixColors.Secondary)
                }

                if (state.runtime.videoQualities.isNotEmpty()) {
                    state.runtime.videoQualities.forEach { q ->
                        val selected = !state.runtime.isAutoQuality && q.isSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.25f) else ZenflixColors.SurfaceElevated)
                                .clickable {
                                    vm.selectVideoQuality(q)
                                    showQualitySheet = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(q.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                if (q.bitrate > 0) {
                                    Text("%.1f Mbps".format(q.bitrate / 1_000_000f), color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                                }
                            }
                            if (selected) BadgePill("SELECTED", textColor = ZenflixColors.Secondary)
                        }
                    }
                } else {
                    Text(
                        text = if (state.runtime.videoHeight > 0) {
                            "This stream only provides ${state.runtime.videoHeight}p in its playlist."
                        } else {
                            "Stream resolutions appear once the video manifest loads."
                        },
                        color = ZenflixColors.OnSurfaceMuted,
                        fontSize = 12.sp
                    )
                }

                val beamcubeAltResolutions = if (
                    activeSource?.providerId == "beamcube" &&
                    state.runtime.videoQualities.size <= 1
                ) {
                    state.sources.filter {
                        it.providerId == "beamcube" && it.id != activeSource.id
                    }
                } else {
                    emptyList()
                }
                if (beamcubeAltResolutions.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text("Stream Quality Options", color = ZenflixColors.Secondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    beamcubeAltResolutions.forEach { src ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ZenflixColors.SurfaceElevated)
                                .clickable {
                                    vm.selectSource(src)
                                    showQualitySheet = false
                                }
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = src.qualityLabel.ifBlank { src.label },
                                color = Color.White,
                                fontWeight = FontWeight.Medium
                            )
                            Text("Switch Stream", color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    // Playback Servers Sheet
    if (showServersSheet) {
        val serversSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val hasSub = remember(state.sources) { state.sources.any { it.lang.equals("sub", true) || it.lang == "multi" } }
        val hasDub = remember(state.sources) { state.sources.any { it.lang.equals("dub", true) || it.lang == "multi" } }
        val showAudioFilter = hasSub && hasDub
        var audioFilter by remember(showAudioFilter) { mutableStateOf("all") } // "all", "sub", "dub"
        val filteredSources = remember(state.sources, audioFilter, showAudioFilter) {
            if (!showAudioFilter) {
                state.sources
            } else {
                when (audioFilter) {
                    "sub" -> state.sources.filter { it.lang.equals("sub", true) || it.lang == "multi" || it.lang == null }
                    "dub" -> state.sources.filter { it.lang.equals("dub", true) || it.lang == "multi" }
                    else -> state.sources
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = { showServersSheet = false },
            sheetState = serversSheetState,
            containerColor = ZenflixColors.Surface
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Playback Servers (${state.sources.size})", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (showAudioFilter) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("all" to "All", "sub" to "Sub", "dub" to "Dub").forEach { (key, title) ->
                            FilterChip(
                                selected = audioFilter == key,
                                onClick = { audioFilter = key },
                                label = { Text(title) }
                            )
                        }
                    }
                }
                LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filteredSources, key = { it.id }) { src ->
                        val selected = src.id == activeSource?.id
                        val kindText = when (src.kind) {
                            SourceKind.LOCAL_OFFLINE -> "Offline"
                            SourceKind.NATIVE_HLS -> "Native Stream"
                            SourceKind.NATIVE_DASH -> "Adaptive DASH"
                            SourceKind.DIRECT_FILE -> "Direct Video"
                            SourceKind.EMBED_WEB -> "Web Server"
                        }
                        val audioTag = when (src.lang?.lowercase()) {
                            "sub" -> "SUB"
                            "dub" -> "DUB"
                            "multi" -> "MULTI"
                            else -> null
                        }
                        val rightBadge = src.qualityLabel.takeIf {
                            it.isNotBlank() && !src.label.contains(it, ignoreCase = true)
                        }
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
                            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(src.label, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    audioTag?.let { tag ->
                                        Text(tag, color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                        Text("•", color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                                    }
                                    Text(kindText, color = ZenflixColors.OnSurfaceMuted, fontSize = 11.sp)
                                    src.languageTag?.let { langTag ->
                                        Text("• $langTag", color = ZenflixColors.Secondary, fontSize = 11.sp)
                                    }
                                    if (src.isRecommended) {
                                        Text("• Recommended", color = ZenflixColors.Green, fontSize = 11.sp)
                                    }
                                }
                            }
                            if (rightBadge != null) BadgePill(rightBadge, textColor = ZenflixColors.Secondary)
                        }
                    }
                }
            }
        }
    }

    // Audio Tracks (when multi-audio) & Subtitles Sheet
    if (showTracksSheet) {
        val tracksSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showTracksSheet = false },
            sheetState = tracksSheetState,
            containerColor = ZenflixColors.Surface
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(340.dp).padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.runtime.audioTracks.size > 1) {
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
        val settingsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = settingsSheetState,
            containerColor = ZenflixColors.Surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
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
                        Icon(ZenflixIcons.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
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
