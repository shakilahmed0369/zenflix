package com.zenflix.core.player

import com.zenflix.core.database.DownloadDao
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.BeamcubeApiClient
import com.zenflix.core.network.VidSrcApiClient
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

enum class SourceKind {
    LOCAL_OFFLINE,
    NATIVE_HLS,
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
    val propagateStreamToken: Boolean = false,
    val mimeType: String? = null
) {
    companion object {
        const val MIME_TYPE_HLS = "application/x-mpegURL"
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
    private val downloadDao: DownloadDao
) {
    suspend fun resolve(
        titleId: String,
        season: Int?,
        episode: Int?,
        preferDubForAnime: Boolean = false,
        preferredSubLang: String = "en",
        isSeries: Boolean = false
    ): PlaybackBundle = coroutineScope {
        val epKey = if (season != null && episode != null) "s${season}e${episode}" else "m"

        val playDeferred = async {
            runCatching { beamcubeApi.getPlaySources(titleId, season, episode) }.getOrNull()
        }
        val serversDeferred = async {
            runCatching { beamcubeApi.getServers(titleId, season, episode) }.getOrNull()
        }
        val subsDeferred = async {
            runCatching { beamcubeApi.getSubtitles(titleId, season, episode) }.getOrDefault(emptyList())
        }
        val skipsDeferred = async {
            if (season != null && episode != null) {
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
                        label = if (idx == 0) "Beamcube Primary ($qLabel)" else "Beamcube Alt ${idx + 1} ($qLabel)",
                        kind = SourceKind.NATIVE_HLS,
                        url = src.file,
                        mirrorHosts = src.also,
                        qualityLabel = qLabel,
                        isRecommended = offlinePath == null && idx == 0
                    )
                )
            }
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
                        isRecommended = offlinePath == null && playResp?.sources.isNullOrEmpty() && idx == 0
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
                        serversResp?.sources.isNullOrEmpty()
                )
            )
        }

        // Pick best default source (Offline -> Native HLS -> Anime/External Embed)
        val defaultSrc = when {
            offlinePath != null -> sources.firstOrNull { it.kind == SourceKind.LOCAL_OFFLINE }
            sources.any { it.kind == SourceKind.NATIVE_HLS } -> sources.first { it.kind == SourceKind.NATIVE_HLS }
            titleId.startsWith("al") && preferDubForAnime ->
                sources.firstOrNull { it.kind == SourceKind.EMBED_WEB && it.lang.equals("dub", ignoreCase = true) }
                    ?: sources.firstOrNull { it.kind == SourceKind.EMBED_WEB }
            else -> sources.firstOrNull { it.kind == SourceKind.EMBED_WEB } ?: sources.firstOrNull()
        }

        val sortedSubs = subsDeferred.await().sortedWith(
            compareBy<SubtitleTrackDto>(
                { !it.language.equals(preferredSubLang, ignoreCase = true) },
                { !it.language.equals("en", ignoreCase = true) },
                { it.sdh },
                { it.label }
            )
        )

        PlaybackBundle(
            titleId = titleId,
            episodeKey = epKey,
            sources = sources,
            defaultSource = defaultSrc,
            subtitles = sortedSubs,
            skips = skipsDeferred.await()
        )
    }

    private suspend fun findLocalCompletedDownload(titleId: String, episodeKey: String): String? {
        val completed = downloadDao.getCompleted(titleId, episodeKey) ?: return null
        val f = File(completed.localPath)
        return if (f.exists() && f.length() > 0L) f.absolutePath else null
    }
}
