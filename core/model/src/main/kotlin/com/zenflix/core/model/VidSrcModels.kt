package com.zenflix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class VidSrcSeasonInfo(
    val season: Int = 0,
    val episodes: Int = 0,
    @SerialName("first_episode") val firstEpisode: Int = 0,
    @SerialName("last_episode") val lastEpisode: Int = 0,
    val quality: String? = null
)

@Serializable
data class VidSrcInfo(
    @SerialName("status_code") val statusCode: Int = 0,
    val type: String = "",
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("tmdb_id") val tmdbId: String? = null,
    val title: String? = null,
    @SerialName("show_title") val showTitle: String? = null,
    val year: Int? = null,
    val quality: String? = null,
    val poster: String? = null,
    @SerialName("imdb_rating") val imdbRating: Double? = null,
    @SerialName("embed_url") val embedUrl: String? = null,
    @SerialName("embed_url_tmdb") val embedUrlTmdb: String? = null,
    @SerialName("time_added") val timeAdded: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val seasons: List<VidSrcSeasonInfo> = emptyList(),
    @SerialName("total_episodes") val totalEpisodes: Int? = null
)

@Serializable
data class VidSrcLatestItem(
    @SerialName("imdb_id") val imdbId: String? = null,
    @SerialName("tmdb_id") val tmdbId: String? = null,
    val title: String? = null,
    @SerialName("show_title") val showTitle: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    @SerialName("embed_url") val embedUrl: String = "",
    @SerialName("embed_url_tmdb") val embedUrlTmdb: String? = null,
    val quality: String? = null,
    @SerialName("time_added") val timeAdded: String? = null
)

@Serializable
data class VidSrcLatestPage(
    val result: List<VidSrcLatestItem> = emptyList(),
    val pages: Int = 0
)
