package com.zenflix.core.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.PlaybackRequestContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject

data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val isSelected: Boolean
)

data class VideoQualityOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val height: Int,
    val bitrate: Int,
    val label: String,
    val isSelected: Boolean
)

data class EmbeddedTextOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val language: String?,
    val isSelected: Boolean
)

data class PlayerRuntimeState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val isEnded: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val aspectMode: AspectMode = AspectMode.FIT,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val videoQualities: List<VideoQualityOption> = emptyList(),
    val isAutoQuality: Boolean = true,
    val embeddedTextTracks: List<EmbeddedTextOption> = emptyList(),
    val primaryCueText: String = "",
    val secondaryCueText: String = "",
    val activeSkip: SkipSegment? = null,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class ZenflixPlayerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val deviceProfiler: DeviceProfiler
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickerJob: Job? = null

    private var trackSelector: DefaultTrackSelector? = null
    private var exoPlayer: ExoPlayer? = null

    private var currentMirrorHosts: List<String> = emptyList()
    private var currentMirrorIdx = 0
    private var currentSourceUrl: String = ""
    @Volatile private var activePlaylistKey: String? = null

    private var primarySubCues: List<SubtitleCue> = emptyList()
    private var secondarySubCues: List<SubtitleCue> = emptyList()
    private var subtitleDelayMs: Long = 0L
    private var skips: List<SkipSegment> = emptyList()
    private var autoSkipIntro: Boolean = false
    private var autoSkipCredits: Boolean = false
    private var lastAutoSkippedStart: Double? = null

    private val _state = MutableStateFlow(PlayerRuntimeState())
    val state: StateFlow<PlayerRuntimeState> = _state.asStateFlow()

    var onProgressHeartbeat: ((positionMs: Long, durationMs: Long) -> Unit)? = null
    var onPlaybackEnded: (() -> Unit)? = null

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }

        val selector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setPreferredAudioLanguage("en")
                    .setTunnelingEnabled(false)
            )
        }
        trackSelector = selector

        val renderersFactory = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val baseDataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val wrappedDataSourceFactory = DataSource.Factory {
            AnimeStreamDataSource(baseDataSourceFactory.createDataSource()) { activePlaylistKey }
        }
        val mediaSourceFactory = DefaultMediaSourceFactory(wrappedDataSourceFactory)
            .setLoadErrorHandlingPolicy(MirrorRetryPolicy())

        val isLowRam = deviceProfiler.isLowRamDevice
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (isLowRam) 8_000 else 12_000,
                if (isLowRam) 24_000 else 45_000,
                if (isLowRam) 1_200 else 1_500,
                if (isLowRam) 2_500 else 3_000
            )
            .setBackBuffer(if (isLowRam) 0 else 10_000, false)
            .setPrioritizeTimeOverSizeThresholds(!isLowRam)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(selector)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .build()

        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val ended = playbackState == Player.STATE_ENDED
                _state.update {
                    it.copy(
                        isBuffering = playbackState == Player.STATE_BUFFERING,
                        isEnded = ended,
                        durationMs = player.duration.coerceAtLeast(0L)
                    )
                }
                if (ended) {
                    onPlaybackEnded?.invoke()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
            }

            override fun onTracksChanged(tracks: Tracks) {
                refreshTracks(tracks)
            }

            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                _state.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                // Mirror failover for HLS sources with also[] hosts
                if (tryNextMirror(player)) return
                _state.update {
                    it.copy(
                        isBuffering = false,
                        errorMessage = error.localizedMessage ?: "Playback failed (${error.errorCodeName})"
                    )
                }
            }
        })

        exoPlayer = player
        startTicker()
        return player
    }

    fun playSource(
        source: ResolvedPlayableSource,
        resumePositionMs: Long = 0L,
        skips: List<SkipSegment> = emptyList(),
        autoSkipIntro: Boolean = false,
        autoSkipCredits: Boolean = false
    ) {
        this.currentMirrorHosts = source.mirrorHosts
        this.currentMirrorIdx = 0
        this.currentSourceUrl = source.url
        this.activePlaylistKey = source.playlistKey
        if (source.requestReferer != null || source.requestHeaders.isNotEmpty() || source.noDefaultReferer) {
            PlaybackRequestContext.activate(
                url = source.url,
                referer = source.requestReferer,
                propagateToken = source.propagateStreamToken,
                extraHeaders = source.requestHeaders,
                noDefaultReferer = source.noDefaultReferer
            )
        } else {
            PlaybackRequestContext.clear()
        }
        this.skips = skips
        this.autoSkipIntro = autoSkipIntro
        this.autoSkipCredits = autoSkipCredits
        this.lastAutoSkippedStart = null

        val player = getOrCreatePlayer()
        _state.update { it.copy(isBuffering = true, isEnded = false, errorMessage = null) }

        val mediaItem = MediaItem.Builder()
            .setUri(source.url)
            .apply { source.mimeType?.let { setMimeType(it) } }
            .build()
        player.setMediaItem(mediaItem, resumePositionMs.coerceAtLeast(0L))
        player.prepare()
        player.playWhenReady = true
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun seekTo(positionMs: Long) {
        val player = exoPlayer ?: return
        val clamped = positionMs.coerceIn(0L, player.duration.coerceAtLeast(0L))
        player.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val player = exoPlayer ?: return
        seekTo(player.currentPosition + deltaMs)
    }

    fun setSpeed(speed: Float) {
        val player = exoPlayer ?: return
        val clamped = speed.coerceIn(0.25f, 3.0f)
        player.playbackParameters = PlaybackParameters(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun setAspectMode(mode: AspectMode) {
        _state.update { it.copy(aspectMode = mode) }
    }

    fun setSubtitleDelay(delayMs: Long) {
        subtitleDelayMs = delayMs
        updateSubtitleCuesNow()
    }

    fun loadPrimarySubtitle(track: SubtitleTrackDto?) {
        if (track == null) {
            primarySubCues = emptyList()
            _state.update { it.copy(primaryCueText = "") }
            return
        }
        scope.launch {
            primarySubCues = WebVttParser.fetchAndParse(okHttpClient, track.src, track.headers)
            updateSubtitleCuesNow()
        }
    }

    fun loadPrimarySubtitleFromText(rawVttOrSrt: String) {
        primarySubCues = WebVttParser.parse(rawVttOrSrt)
        updateSubtitleCuesNow()
    }

    fun loadSecondarySubtitle(track: SubtitleTrackDto?) {
        if (track == null) {
            secondarySubCues = emptyList()
            _state.update { it.copy(secondaryCueText = "") }
            return
        }
        scope.launch {
            secondarySubCues = WebVttParser.fetchAndParse(okHttpClient, track.src, track.headers)
            updateSubtitleCuesNow()
        }
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val player = exoPlayer ?: return
        val selector = trackSelector ?: return
        val group = player.currentTracks.groups.getOrNull(option.groupIndex)?.mediaTrackGroup ?: return
        selector.setParameters(
            selector.buildUponParameters()
                .setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
        )
    }

    fun selectVideoQuality(option: VideoQualityOption?) {
        val player = exoPlayer ?: return
        val selector = trackSelector ?: return
        if (option == null) {
            selector.setParameters(
                selector.buildUponParameters()
                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                    .clearVideoSizeConstraints()
            )
            _state.update { cur ->
                cur.copy(
                    isAutoQuality = true,
                    videoQualities = cur.videoQualities.map { it.copy(isSelected = false) }
                )
            }
            return
        }
        val group = player.currentTracks.groups.getOrNull(option.groupIndex)?.mediaTrackGroup ?: return
        selector.setParameters(
            selector.buildUponParameters()
                .clearVideoSizeConstraints()
                .setOverrideForType(TrackSelectionOverride(group, option.trackIndex))
        )
        _state.update { cur ->
            cur.copy(
                isAutoQuality = false,
                videoQualities = cur.videoQualities.map { q ->
                    q.copy(isSelected = q.height == option.height && q.groupIndex == option.groupIndex)
                }
            )
        }
    }

    fun skipActiveSegment() {
        val seg = _state.value.activeSkip ?: return
        val targetMs = ((seg.end ?: (seg.start + 15.0)) * 1000.0).toLong()
        seekTo(targetMs)
    }

    fun pause() {
        exoPlayer?.pause()
    }

    fun clearMediaSession() {
        PlaybackRequestContext.clear()
    }

    fun release() {
        PlaybackRequestContext.clear()
        tickerJob?.cancel()
        tickerJob = null
        exoPlayer?.release()
        exoPlayer = null
        trackSelector = null
        primarySubCues = emptyList()
        secondarySubCues = emptyList()
    }

    private fun tryNextMirror(player: ExoPlayer): Boolean {
        if (currentMirrorIdx >= currentMirrorHosts.size) return false
        val currentUri = Uri.parse(currentSourceUrl)
        val mirrorBase = Uri.parse(currentMirrorHosts[currentMirrorIdx++])
        val nextHost = mirrorBase.host ?: return false
        val swapped = currentUri.buildUpon().authority(nextHost).build().toString()
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        currentSourceUrl = swapped
        player.setMediaItem(MediaItem.fromUri(swapped), resumePos)
        player.prepare()
        player.playWhenReady = true
        return true
    }

    private fun startTicker() {
        tickerJob?.cancel()
        var lastSaveAt = 0L
        tickerJob = scope.launch {
            while (true) {
                val player = exoPlayer
                var playing = false
                if (player != null) {
                    playing = player.isPlaying
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.coerceAtLeast(0L)
                    val buf = player.bufferedPosition.coerceAtLeast(0L)

                    val activeSkip = if (skips.isEmpty()) {
                        null
                    } else {
                        val posSec = pos / 1000.0
                        skips.firstOrNull { seg ->
                            val endSec = seg.end ?: (seg.start + 90.0)
                            posSec >= seg.start && posSec < endSec - 1.0
                        }
                    }

                    if (activeSkip != null && lastAutoSkippedStart != activeSkip.start) {
                        val shouldAuto = (activeSkip.kind == "intro" && autoSkipIntro) ||
                            ((activeSkip.kind == "credits" || activeSkip.kind == "outro") && autoSkipCredits)
                        val autoEnd = activeSkip.end
                        if (shouldAuto && autoEnd != null) {
                            lastAutoSkippedStart = activeSkip.start
                            player.seekTo((autoEnd * 1000.0).toLong())
                        }
                    }

                    val primaryText = if (primarySubCues.isEmpty()) "" else
                        WebVttParser.findActiveCue(primarySubCues, pos, subtitleDelayMs)
                    val secondaryText = if (secondarySubCues.isEmpty()) "" else
                        WebVttParser.findActiveCue(secondarySubCues, pos, subtitleDelayMs)

                    val cur = _state.value
                    if (
                        cur.positionMs != pos ||
                        cur.durationMs != dur ||
                        cur.bufferedMs != buf ||
                        cur.primaryCueText != primaryText ||
                        cur.secondaryCueText != secondaryText ||
                        cur.activeSkip != activeSkip
                    ) {
                        _state.update {
                            it.copy(
                                positionMs = pos,
                                durationMs = dur,
                                bufferedMs = buf,
                                primaryCueText = primaryText,
                                secondaryCueText = secondaryText,
                                activeSkip = activeSkip
                            )
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (dur > 0L && playing && now - lastSaveAt >= 5000L) {
                        lastSaveAt = now
                        onProgressHeartbeat?.invoke(pos, dur)
                    }
                }
                delay(if (playing) 150L else 400L)
            }
        }
    }

    private fun updateSubtitleCuesNow() {
        val pos = exoPlayer?.currentPosition ?: 0L
        _state.update {
            it.copy(
                primaryCueText = WebVttParser.findActiveCue(primarySubCues, pos, subtitleDelayMs),
                secondaryCueText = WebVttParser.findActiveCue(secondarySubCues, pos, subtitleDelayMs)
            )
        }
    }

    private fun refreshTracks(tracks: Tracks) {
        val audioList = mutableListOf<AudioTrackOption>()
        val videoList = mutableListOf<VideoQualityOption>()
        val textList = mutableListOf<EmbeddedTextOption>()

        tracks.groups.forEachIndexed { gIdx, group ->
            when (group.type) {
                C.TRACK_TYPE_AUDIO -> {
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        val lang = fmt.language
                        val label = fmt.label?.takeIf { it.isNotBlank() }
                            ?: lang?.uppercase()
                            ?: "Audio ${audioList.size + 1}"
                        audioList.add(
                            AudioTrackOption(
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                label = label,
                                language = lang,
                                isSelected = group.isTrackSelected(tIdx)
                            )
                        )
                    }
                }
                C.TRACK_TYPE_VIDEO -> {
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        if (fmt.height > 0 && group.isTrackSupported(tIdx)) {
                            val label = if (fmt.height >= 2160) "4K (2160p)" else "${fmt.height}p"
                            videoList.add(
                                VideoQualityOption(
                                    groupIndex = gIdx,
                                    trackIndex = tIdx,
                                    height = fmt.height,
                                    bitrate = fmt.bitrate,
                                    label = label,
                                    isSelected = group.isTrackSelected(tIdx)
                                )
                            )
                        }
                    }
                }
                C.TRACK_TYPE_TEXT -> {
                    for (tIdx in 0 until group.length) {
                        val fmt = group.getTrackFormat(tIdx)
                        val label = fmt.label?.takeIf { it.isNotBlank() }
                            ?: fmt.language?.uppercase()
                            ?: "Sub ${textList.size + 1}"
                        textList.add(
                            EmbeddedTextOption(
                                groupIndex = gIdx,
                                trackIndex = tIdx,
                                label = label,
                                language = fmt.language,
                                isSelected = group.isTrackSelected(tIdx)
                            )
                        )
                    }
                }
            }
        }

        _state.update {
            it.copy(
                audioTracks = audioList,
                videoQualities = videoList.distinctBy { q -> q.height }.sortedByDescending { q -> q.height },
                embeddedTextTracks = textList
            )
        }
    }

    private class MirrorRetryPolicy : DefaultLoadErrorHandlingPolicy(3) {
        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val code = (loadErrorInfo.exception as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            return if (code == 403 || code == 404 || code == 410) C.TIME_UNSET
            else super.getRetryDelayMsFor(loadErrorInfo)
        }
    }
}
