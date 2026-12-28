package com.zenflix.core.network

import com.zenflix.core.model.BeamcubeAvailability
import com.zenflix.core.model.PlayResponse
import com.zenflix.core.model.ServersResponse
import com.zenflix.core.model.SkipsResponse
import com.zenflix.core.model.SubsResponse
import com.zenflix.core.model.SubtitleTrackDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BeamcubeApiClient @Inject constructor(
    private val okHttp: OkHttpClient,
    private val json: Json
) {
    companion object {
        const val BASE_URL = "https://embed.beamcube.top"
    }

    suspend fun checkAvailability(
        kind: String, // "movie", "tv", "anime"
        id: String,
        season: Int? = null,
        episode: Int? = null
    ): BeamcubeAvailability {
        val cleanId = if (kind == "anime") id.removePrefix("al") else id
        val path = when (kind) {
            "tv" -> "/embed/tv/$cleanId/${season ?: 1}/${episode ?: 1}.json"
            "anime" -> "/embed/anime/$cleanId/${episode ?: 1}.json"
            else -> "/embed/movie/$cleanId.json"
        }
        return getJson("$BASE_URL$path")
    }

    suspend fun getPlaySources(
        id: String,
        season: Int? = null,
        episode: Int? = null
    ): PlayResponse {
        val query = buildQuery(id, season, episode)
        return getJson("$BASE_URL/api/play?$query")
    }

    suspend fun getServers(
        id: String,
        season: Int? = null,
        episode: Int? = null
    ): ServersResponse {
        val query = buildQuery(id, season, episode)
        return getJson("$BASE_URL/api/servers?$query")
    }

    suspend fun getSubtitles(
        id: String,
        season: Int? = null,
        episode: Int? = null
    ): List<SubtitleTrackDto> {
        val query = buildQuery(id, season, episode)
        val resp: SubsResponse = getJson("$BASE_URL/api/subs?$query")
        return resp.tracks.map { track ->
            val resolvedSrc = when {
                track.src.startsWith("http") -> track.src
                track.src.startsWith("/") -> "$BASE_URL${track.src}"
                else -> "$BASE_URL/${track.src}"
            }
            track.copy(src = resolvedSrc)
        }
    }

    suspend fun getSkips(
        id: String,
        season: Int,
        episode: Int
    ): SkipsResponse = getJson("$BASE_URL/api/skips?id=$id&s=$season&e=$episode")

    private fun buildQuery(id: String, season: Int?, episode: Int?): String =
        if (season != null && episode != null) {
            "id=$id&s=$season&e=$episode"
        } else {
            "id=$id"
        }

    private suspend inline fun <reified T> getJson(url: String): T {
        val body = withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header("Referer", "$BASE_URL/")
                .build()
            okHttp.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code} for $url")
                }
                resp.body?.string().orEmpty()
            }
        }
        return json.decodeFromString(body)
    }
}
