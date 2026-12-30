package com.zenflix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

@Serializable
data class CatalogInfo(
    val count: Long = 0,
    val anime: Long = 0,
    val plays: Long = 0,
    val genres: List<String> = emptyList(),
    val made: String = ""
)

@Serializable
data class BrowseResponse(
    val total: Int = 0,
    val items: List<TitleCard> = emptyList(),
    val more: JsonElement? = null,
    val topic: String? = null
) {
    val hasMore: Boolean
        get() = (more as? JsonPrimitive)?.let {
            it.booleanOrNull == true || it.intOrNull == 1 || it.contentOrNull == "1"
        } ?: false
}

@Serializable
data class RowsResponse(
    val rows: List<TitleCard> = emptyList(),
    val none: List<String> = emptyList()
)

@Serializable
data class HasResponse(
    val on: List<String> = emptyList(),
    val known: Int = 0,
    val uhd: List<String> = emptyList(),
    val cinema: List<String> = emptyList()
)

@Serializable
data class IndexPayload(
    val genres: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val rows: List<TitleCard> = emptyList()
)

@Serializable
data class NamesPayload(
    val p: List<String> = emptyList()
)

@Serializable
data class CastResponse(
    val cast: List<CastMember> = emptyList()
)

@Serializable
data class LikeResponse(
    val movie: List<TitleCard> = emptyList(),
    val tv: List<TitleCard> = emptyList()
)

@Serializable
data class NextUpResponse(
    val id: String = "",
    val part: TitleCard? = null,
    val like: List<TitleCard> = emptyList()
)

@Serializable
data class TonightResponse(
    val items: List<TitleCard> = emptyList()
)

@Serializable
data class PlaySource(
    val file: String = "",
    val type: String = "hls",
    val height: Int = 0,
    val also: List<String> = emptyList()
)

@Serializable
data class PlayResponse(
    val sources: List<PlaySource> = emptyList(),
    val tracks: List<SubtitleTrackDto> = emptyList(),
    val outside: Int = 0
)

@Serializable
data class ServerSource(
    val kind: String = "embed",
    val name: String = "",
    val lang: String? = null,
    val group: String? = null,
    val sandbox: Boolean = false,
    val src: String = ""
)

@Serializable
data class ServersResponse(
    val sources: List<ServerSource> = emptyList()
)

@Serializable
data class SubtitleTrackDto(
    val language: String = "en",
    val label: String = "",
    val sdh: Boolean = false,
    val src: String = "",
    val mimeType: String? = null,
    val headers: Map<String, String> = emptyMap()
)

@Serializable
data class SubsResponse(
    val tracks: List<SubtitleTrackDto> = emptyList()
)

@Serializable
data class SkipSegment(
    val kind: String = "",
    val start: Double = 0.0,
    val end: Double? = null
)

@Serializable
data class SkipsResponse(
    val skip: List<SkipSegment> = emptyList()
)

@Serializable
data class BeamcubeAvailability(
    val available: Boolean = false,
    val type: String = "",
    val title: String = "",
    val year: Int = 0,
    val tmdb: Long? = null,
    val imdb: String? = null,
    val anilist: Long? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val quality: String? = null
)

@Serializable
data class DirectFileEntry(
    val name: String,
    val url: String,
    val sizeLabel: String = "",
    val resolution: String = "",
    val audioTags: List<String> = emptyList(),
    val isDirectory: Boolean = false
)

@Serializable
data class HomeRail(
    val id: String,
    val title: String,
    val items: List<TitleCard>,
    val isRanked: Boolean = false
)

@Serializable
data class HomeFeed(
    val heroItems: List<TitleCard> = emptyList(),
    val rails: List<HomeRail> = emptyList(),
    val spotlight: TitleCard? = null,
    val genres: List<String> = emptyList()
)

@Serializable
data class FranchiseSummary(
    val slug: String,
    val name: String,
    val titleCount: Int = 0,
    val poster: ImageAsset? = null,
    val backdrop: ImageAsset? = null
)

@Serializable
data class FranchiseDetail(
    val slug: String,
    val name: String,
    val titles: List<TitleCard> = emptyList()
)

@Serializable
data class ScheduleEntry(
    val title: TitleCard,
    val kind: String, // "episode", "anime", "theatre", "digital"
    val timestampSec: Long,
    val dateStr: String?,
    val season: Int = 0,
    val episode: Int = 0,
    val episodeName: String = ""
)
