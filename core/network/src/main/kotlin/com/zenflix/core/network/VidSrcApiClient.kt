package com.zenflix.core.network

import com.zenflix.core.model.VidSrcInfo
import com.zenflix.core.model.VidSrcLatestPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToLong

/**
 * Client for the VidSrc embed API (https://vidsrc.sh/vidsrc/docs/).
 *
 * VidSrc serves a web embed player in addition to the JSON metadata endpoints.
 * The player URL is exposed to Zenflix as an EMBED_WEB source, while the `/info`
 * endpoints verify availability and provide a quality label.
 */
@Singleton
class VidSrcApiClient @Inject constructor(
    private val okHttp: OkHttpClient,
    private val json: Json
) {
    companion object {
        const val BASE_URL = "https://vidsrc.sh"

        private val IMDB_ID_REGEX = Regex("^tt\\d+$")
        private val NUMERIC_ID_REGEX = Regex("^\\d+$")

        val VID_SRC_DOMAINS = setOf(
            "vidsrc.sh",
            "vidsrcme.ru",
            "vidsrcme.su",
            "vidsrc-me.ru",
            "vidsrc-me.su",
            "vidsrc-embed.ru",
            "vidsrc-embed.su",
            "vsrc.su",
            "vidsrc2.ru"
        )

        fun supportsId(id: String): Boolean =
            IMDB_ID_REGEX.matches(id) || NUMERIC_ID_REGEX.matches(id)

        fun isVidSrcHost(host: String): Boolean {
            val clean = host.lowercase()
            return VID_SRC_DOMAINS.any { domain ->
                clean == domain || clean.endsWith(".$domain")
            }
        }

        /**
         * Adds/replaces the `startAt` query parameter (seconds) so VidSrc starts
         * at the current position when switching sources or reopening a title.
         */
        fun withStartAt(url: String, positionMs: Long): String {
            if (positionMs <= 0L) return url
            val seconds = (positionMs / 1000.0).roundToLong()
            if (seconds <= 0L) return url
            val parsed = url.toHttpUrlOrNull() ?: return url
            return parsed.newBuilder()
                .setQueryParameter("startAt", seconds.toString())
                .build()
                .toString()
        }
    }

    internal var baseUrl: String = BASE_URL

    enum class IdListFile(val fileName: String) {
        MOVIE_IMDB("movie_imdb.txt"),
        MOVIE_TMDB("movie_tmdb.txt"),
        TV_IMDB("tv_imdb.txt"),
        TV_TMDB("tv_tmdb.txt"),
        EPISODE_TMDB("eps_tmdb.txt"),
        EPISODE_IMDB("eps_imdb.txt")
    }

    suspend fun getMovieInfo(id: String): VidSrcInfo? =
        getInfoOrNull("/info/movie/$id.json")

    suspend fun getTvShowInfo(id: String): VidSrcInfo? =
        getInfoOrNull("/info/tv/$id.json")

    suspend fun getEpisodeInfo(id: String, season: Int, episode: Int): VidSrcInfo? =
        getInfoOrNull("/info/tv/$id/$season/$episode.json")

    fun buildMovieEmbedUrl(
        id: String,
        autoplay: Boolean = false,
        defaultSubtitleLang: String? = null
    ): String = buildEmbedUrl(
        path = "/embed/movie/$id",
        autoplay = autoplay,
        autoNext = false,
        defaultSubtitleLang = defaultSubtitleLang
    )

    fun buildTvEmbedUrl(
        id: String,
        season: Int? = null,
        episode: Int? = null,
        autoNext: Boolean = true,
        autoplay: Boolean = false,
        defaultSubtitleLang: String? = null
    ): String {
        val path = if (season != null && episode != null) {
            "/embed/tv/$id/$season/$episode"
        } else {
            "/embed/tv/$id"
        }
        return buildEmbedUrl(
            path = path,
            autoplay = autoplay,
            autoNext = autoNext,
            defaultSubtitleLang = defaultSubtitleLang
        )
    }

    suspend fun getLatestMovies(page: Int = 1): VidSrcLatestPage =
        getJson("$baseUrl/movies/latest/page-$page.json")

    suspend fun getLatestTvShows(page: Int = 1): VidSrcLatestPage =
        getJson("$baseUrl/tvshows/latest/page-$page.json")

    suspend fun getLatestEpisodes(page: Int = 1): VidSrcLatestPage =
        getJson("$baseUrl/episodes/latest/page-$page.json")

    suspend fun getIdList(file: IdListFile): List<String> =
        getText("$baseUrl/ids/${file.fileName}")
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()

    private fun buildEmbedUrl(
        path: String,
        autoplay: Boolean,
        autoNext: Boolean,
        defaultSubtitleLang: String?
    ): String {
        val url = "$baseUrl$path".toHttpUrl().newBuilder()
        if (autoplay) url.addQueryParameter("autoplay", "1")
        if (autoNext) url.addQueryParameter("autonext", "1")
        val lang = defaultSubtitleLang?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals("off", ignoreCase = true) }
        if (lang != null) url.addQueryParameter("ds_lang", lang)
        return url.build().toString()
    }

    private suspend fun getInfoOrNull(path: String): VidSrcInfo? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$baseUrl$path")
            .header("Referer", "$baseUrl/")
            .header("Accept", "application/json")
            .build()
        okHttp.newCall(request).execute().use { resp ->
            if (resp.code == 404) return@withContext null
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code} for VidSrc $path")
            val body = resp.body?.string().orEmpty()
            val parsed = runCatching { json.decodeFromString<VidSrcInfo>(body) }.getOrNull()
            parsed?.takeIf { it.statusCode == 0 || it.statusCode == 200 }
        }
    }

    private suspend inline fun <reified T> getJson(url: String): T {
        val body = getText(url)
        return json.decodeFromString(body)
    }

    private suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Referer", "$baseUrl/")
            .build()
        okHttp.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} for $url")
            }
            resp.body?.string().orEmpty()
        }
    }
}
