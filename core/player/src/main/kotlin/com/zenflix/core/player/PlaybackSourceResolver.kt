package com.zenflix.core.player

import com.zenflix.core.database.DeviceProfiler
import com.zenflix.core.database.DownloadDao
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.BeamcubeApiClient
import com.zenflix.core.network.VidSrcApiClient
import com.zenflix.core.network.anime.AnimeProviderRegistry
import com.zenflix.core.network.anime.OnePaceProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class SourceKind {
    LOCAL_OFFLINE,
    NATIVE_HLS,
    NATIVE_DASH,
    DIRECT_FILE,
    EMBED_WEB
}

data class ResolvedPlayableSource(
    val id: String,
    val label: String,
    val kind: SourceKind,
    val url: String,
    val mirrorHosts: List<String> = emptyList(),
    val lang: String? = null, // e.g., "sub", "dub", "multi"
    val qualityLabel: String = "",
    val isRecommended: Boolean = false,
    val requestReferer: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val propagateStreamToken: Boolean = false,
    val mimeType: String? = null,
    val providerId: String? = null,
    val variantLabel: String? = null,
    val languageTag: String? = null,
    val playlistKey: String? = null,
    val noDefaultReferer: Boolean = false,
    val subtitles: List<SubtitleTrackDto> = emptyList(),
    val skips: List<SkipSegment> = emptyList(),
    val subtitleOffsetMs: Long = 0L
) {
    companion object {
        const val MIME_TYPE_HLS = "application/x-mpegURL"
        const val MIME_TYPE_DASH = "application/dash+xml"
    }
}

data class PlaybackBundle(
    val titleId: String,
    val episodeKey: String,
    val sources: List<ResolvedPlayableSource>,
    val defaultSource: ResolvedPlayableSource?,
    val subtitles: List<SubtitleTrackDto>,
    val skips: List<SkipSegment>
)

@Singleton
class PlaybackSourceResolver @Inject constructor(
    private val beamcubeApi: BeamcubeApiClient,
    private val vidSrcApi: VidSrcApiClient,
    private val downloadDao: DownloadDao,
    private val animeRegistry: AnimeProviderRegistry,
    private val prefs: ZenflixPrefs,
    private val deviceProfiler: DeviceProfiler
) {
    suspend fun resolve(
        titleId: String,
        season: Int?,
        episode: Int?,
        preferDubForAnime: Boolean = false,
        preferredSubLang: String = "en",
        isSeries: Boolean = false,
        titleName: String? = null,
        isKidsProfile: Boolean = false
    ): PlaybackBundle = coroutineScope {
        val epKey = if (season != null && episode != null) "s${season}e${episode}" else "m"
        val isAnimeTitle = titleId.startsWith("al") || titleId == OnePaceProvider.SYNTHETIC_ID
        val settings = prefs.settings.first()

        val playDeferred = async {
            if (titleId == OnePaceProvider.SYNTHETIC_ID) null
            else runCatching { beamcubeApi.getPlaySources(titleId, season, episode) }.getOrNull()
        }
        val serversDeferred = async {
            if (titleId == OnePaceProvider.SYNTHETIC_ID) null
            else runCatching { beamcubeApi.getServers(titleId, season, episode) }.getOrNull()
        }
        val subsDeferred = async {
            if (titleId == OnePaceProvider.SYNTHETIC_ID) emptyList()
            else runCatching { beamcubeApi.getSubtitles(titleId, season, episode) }.getOrDefault(emptyList())
        }
        val skipsDeferred = async {
            if (season != null && episode != null && titleId != OnePaceProvider.SYNTHETIC_ID) {
                runCatching { beamcubeApi.getSkips(titleId, season, episode).skip }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
        }
        val vidSrcDeferred = async {
            if (!VidSrcApiClient.supportsId(titleId)) {
                null
            } else {
                runCatching {
                    when {
                        season != null && episode != null ->
                            vidSrcApi.getEpisodeInfo(titleId, season, episode)
                        isSeries -> vidSrcApi.getTvShowInfo(titleId)
                        else -> vidSrcApi.getMovieInfo(titleId)
                    }
                }.getOrNull()
            }
        }
        val animeStreamsDeferred = async {
            if (!isAnimeTitle) return@async emptyList()
            val epNum = episode ?: 1
            runCatching {
                animeRegistry.resolveForTitle(
                    titleId = titleId,
                    fallbackTitle = titleName,
                    episode = epNum,
                    preferDub = preferDubForAnime,
                    preferredSubLang = preferredSubLang,
                    disabledProviders = settings.disabledAnimeProviders,
                    preferredProviderId = settings.preferredAnimeProvider,
                    allowAdult = settings.allowAdultAnimeSources && !isKidsProfile,
                    isLowRam = deviceProfiler.isLowRamDevice,
                    kartoonsToken = settings.kartoonsAccountToken,
                    riftFirebaseApiKey = settings.riftFirebaseApiKey
                )
            }.getOrDefault(emptyList())
        }

        val sources = mutableListOf<ResolvedPlayableSource>()

        // Tier 0: Local Offline Download (if completed)
        val offlinePath = findLocalCompletedDownload(titleId, epKey)
        if (offlinePath != null) {
            sources.add(
                ResolvedPlayableSource(
                    id = "offline",
                    label = "Downloaded (Offline)",
                    kind = SourceKind.LOCAL_OFFLINE,
                    url = File(offlinePath).toURI().toString(),
                    qualityLabel = "Offline",
                    isRecommended = true
                )
            )
        }

        // Tier 1: Primary Native HLS from /api/play
        val playResp = playDeferred.await()
        playResp?.sources?.forEachIndexed { idx, src ->
            if (src.file.isNotBlank()) {
                val qLabel = when {
                    src.height >= 2160 -> "4K"
                    src.height >= 1080 -> "1080p"
                    src.height >= 720 -> "720p"
                    src.height > 0 -> "${src.height}p"
                    else -> "HD"
                }
                sources.add(
                    ResolvedPlayableSource(
                        id = "hls_$idx",
                        label = if (idx == 0) "Beamcube Server 1" else "Beamcube Server ${idx + 1}",
                        kind = SourceKind.NATIVE_HLS,
                        url = src.file,
                        mirrorHosts = src.also,
                        qualityLabel = qLabel,
                        isRecommended = offlinePath == null && idx == 0,
                        providerId = "beamcube"
                    )
                )
            }
        }

        // Tier 1B: Multi-Provider Anime Sources (Miruro + Anivexa + OnePace)
        val animeStreams = animeStreamsDeferred.await()
        animeStreams.forEachIndexed { idx, st ->
            val kind = when (st.kind) {
                AnimeStreamKind.HLS -> SourceKind.NATIVE_HLS
                AnimeStreamKind.DASH -> SourceKind.NATIVE_DASH
                AnimeStreamKind.MP4 -> SourceKind.DIRECT_FILE
                AnimeStreamKind.EMBED -> SourceKind.EMBED_WEB
            }
            val mime = when (st.kind) {
                AnimeStreamKind.HLS -> ResolvedPlayableSource.MIME_TYPE_HLS
                AnimeStreamKind.DASH -> ResolvedPlayableSource.MIME_TYPE_DASH
                else -> null
            }
            val ref = st.headers.entries.firstOrNull { it.key.equals("Referer", true) }?.value
            val desc = AnimeProviderCatalog.find(st.providerId)
            val langTag = st.language ?: desc?.declaredLanguage
            val cleanVariant = st.variantLabel?.takeIf {
                it.isNotBlank() &&
                    !it.equals(st.audio.label, true) &&
                    !it.equals(st.providerLabel, true)
            }
            val displayLabel = if (cleanVariant != null) {
                "${st.providerLabel} · $cleanVariant"
            } else {
                st.providerLabel
            }
            val fallbackBadge = when (kind) {
                SourceKind.EMBED_WEB -> "Web"
                SourceKind.NATIVE_DASH -> "DASH"
                SourceKind.DIRECT_FILE -> "MP4"
                else -> "HLS"
            }
            val cleanQuality = st.qualityLabel
                .takeIf { it.isNotBlank() && !it.equals(cleanVariant, true) && !it.equals(st.providerLabel, true) }
                ?: fallbackBadge
            sources.add(
                ResolvedPlayableSource(
                    id = "anime_${st.providerId}_${st.audio.key}_$idx",
                    label = displayLabel,
                    kind = kind,
                    url = st.url,
                    lang = if (st.isMultiAudio) "multi" else st.audio.key,
                    qualityLabel = cleanQuality,
                    isRecommended = offlinePath == null && playResp?.sources.isNullOrEmpty() && st.isRecommended,
                    requestReferer = ref,
                    requestHeaders = st.headers,
                    mimeType = mime,
                    providerId = st.providerId,
                    variantLabel = st.variantLabel,
                    languageTag = langTag,
                    playlistKey = st.playlistKey,
                    noDefaultReferer = st.headers.isEmpty(),
                    subtitles = st.subtitles,
                    skips = st.skips,
                    subtitleOffsetMs = st.subtitleOffsetMs
                )
            )
        }

        // Tier 2: Fallback & Anime Sub/Dub Embeds from /api/servers
        val serversResp = serversDeferred.await()
        serversResp?.sources?.forEachIndexed { idx, srv ->
            if (srv.src.isNotBlank()) {
                sources.add(
                    ResolvedPlayableSource(
                        id = "srv_$idx",
                        label = srv.name.ifBlank { "Server ${idx + 1}" },
                        kind = SourceKind.EMBED_WEB,
                        url = srv.src,
                        lang = srv.lang,
                        qualityLabel = srv.lang?.uppercase() ?: "Embed",
                        isRecommended = offlinePath == null &&
                            playResp?.sources.isNullOrEmpty() &&
                            animeStreams.isEmpty() &&
                            idx == 0
                    )
                )
            }
        }

        // Tier 3: VidSrc embed player (IMDB / TMDB backed; 404 from /info means unavailable)
        val vidSrcInfo = vidSrcDeferred.await()
        if (vidSrcInfo != null) {
            val isTv = (season != null && episode != null) || isSeries
            val embedUrl = if (isTv) {
                vidSrcApi.buildTvEmbedUrl(
                    id = titleId,
                    season = season,
                    episode = episode,
                    autoNext = true,
                    defaultSubtitleLang = preferredSubLang
                )
            } else {
                vidSrcApi.buildMovieEmbedUrl(
                    id = titleId,
                    defaultSubtitleLang = preferredSubLang
                )
            }
            sources.add(
                ResolvedPlayableSource(
                    id = "vidsrc",
                    label = "VidSrc",
                    kind = SourceKind.EMBED_WEB,
                    url = embedUrl,
                    qualityLabel = vidSrcInfo.quality?.takeIf { it.isNotBlank() } ?: "Web",
                    isRecommended = offlinePath == null &&
                        playResp?.sources.isNullOrEmpty() &&
                        animeStreams.isEmpty() &&
                        serversResp?.sources.isNullOrEmpty()
                )
            )
        }

        val dedupedSources = sources.distinctBy { "${it.url}_${it.lang}_${it.providerId}" }

        // Pick best default source
        val wantedAudioKey = if (preferDubForAnime) AnimeAudio.DUB.key else AnimeAudio.SUB.key
        val defaultSrc = when {
            offlinePath != null -> dedupedSources.firstOrNull { it.kind == SourceKind.LOCAL_OFFLINE }
            isAnimeTitle -> {
                val prefId = settings.preferredAnimeProvider
                val preferredPick = prefId?.let { pid ->
                    dedupedSources.firstOrNull {
                        it.providerId.equals(pid, true) &&
                            (it.lang.equals(wantedAudioKey, true) || it.lang == "multi") &&
                            it.kind != SourceKind.EMBED_WEB
                    } ?: dedupedSources.firstOrNull { it.providerId.equals(pid, true) }
                }
                preferredPick
                    ?: dedupedSources.firstOrNull {
                        it.kind != SourceKind.EMBED_WEB &&
                            it.providerId != null &&
                            it.isRecommended
                    }
                    ?: dedupedSources.firstOrNull { it.kind == SourceKind.NATIVE_HLS || it.kind == SourceKind.NATIVE_DASH || it.kind == SourceKind.DIRECT_FILE }
                    ?: dedupedSources.firstOrNull { it.kind == SourceKind.EMBED_WEB && it.lang.equals(wantedAudioKey, true) }
                    ?: dedupedSources.firstOrNull()
            }
            dedupedSources.any { it.kind == SourceKind.NATIVE_HLS } -> dedupedSources.first { it.kind == SourceKind.NATIVE_HLS }
            else -> dedupedSources.firstOrNull { it.kind == SourceKind.EMBED_WEB } ?: dedupedSources.firstOrNull()
        }

        val baseSubs = subsDeferred.await()
        val animeSubs = defaultSrc?.subtitles.orEmpty()
        val sortedSubs = (animeSubs + baseSubs)
            .distinctBy { it.src }
            .sortedWith(
                compareBy<SubtitleTrackDto>(
                    { !it.language.equals(preferredSubLang, ignoreCase = true) },
                    { !it.language.equals("en", ignoreCase = true) },
                    { it.sdh },
                    { it.label }
                )
            )

        val baseSkips = skipsDeferred.await()
        val finalSkips = defaultSrc?.skips?.takeIf { it.isNotEmpty() } ?: baseSkips

        PlaybackBundle(
            titleId = titleId,
            episodeKey = epKey,
            sources = dedupedSources,
            defaultSource = defaultSrc,
            subtitles = sortedSubs,
            skips = finalSkips
        )
    }

    private suspend fun findLocalCompletedDownload(titleId: String, episodeKey: String): String? {
        val completed = downloadDao.getCompleted(titleId, episodeKey) ?: return null
        val f = File(completed.localPath)
        return if (f.exists() && f.length() > 0L) f.absolutePath else null
    }
}
