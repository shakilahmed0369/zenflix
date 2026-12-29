package com.zenflix.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class ImageAsset(
    val b: String? = null,
    val w: List<Int> = emptyList(),
    val j: Int = 0,
    val h: String? = null,
    val x: String? = null,
    val u: String? = null,
    val r: Double? = null,
    val a: JsonElement? = null,
    val k: Int? = null,
    val up: Double? = null
) {
    val assetKind: String?
        get() = (a as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

@Serializable
data class TitleCard(
    val id: String,
    @SerialName("t") val title: String,
    @SerialName("k") val isSeriesFlag: Int = 0,
    val kind: String? = null,
    @SerialName("y") val year: Int = 0,
    @SerialName("e") val endYear: Int = 0,
    @SerialName("m") val runtimeMinutes: Int = 0,
    @SerialName("s") val seasonCount: Int = 0,
    @SerialName("n") val episodeCount: Int = 0,
    @SerialName("r") val rating: Double? = null,
    @SerialName("v") val votes: Long = 0,
    @SerialName("gn") val genres: List<String> = emptyList(),
    @SerialName("g") val genreIndices: List<Int> = emptyList(),
    @SerialName("p") val poster: ImageAsset? = null,
    @SerialName("w") val backdrop: ImageAsset? = null,
    @SerialName("l") val logo: ImageAsset? = null,
    @SerialName("c") val accentHex: String? = null,
    @SerialName("d") val darkAccentHex: String? = null,
    @SerialName("on") val isPlayable: Int? = null,
    val uhd: Int? = null,
    val age: Int? = null,
    val anime: Int? = null,
    @SerialName("a") val animeFlag: Int? = null,
    @SerialName("st") val status: Int? = null,
    val rt: Int? = null,
    val mc: Int? = null,
    @SerialName("bo") val boxOffice: Long? = null,
    val mal: Double? = null,
    val al: Int? = null,
    val rd: String? = null,
    val le: String? = null,
    val lt: String? = null,
    val fits: Int? = null,
    val by: String? = null,
    val why: List<String> = emptyList(),
    val was: String? = null
) {
    val isSeries: Boolean get() = isSeriesFlag == 1
    val isAnime: Boolean get() = anime == 1 || animeFlag == 1 || id.startsWith("al")
    val isUhd: Boolean get() = uhd == 1
    val isAvailableToPlay: Boolean get() = isPlayable != 0 || id.startsWith("al") || id == "onepace"
    val isAdultContent: Boolean
        get() = (age ?: 0) >= 18 ||
            genres.any { g ->
                g.equals("Hentai", ignoreCase = true) ||
                    g.equals("Erotica", ignoreCase = true) ||
                    g.equals("Adult", ignoreCase = true)
            }
}

@Serializable
data class EpisodeItem(
    @SerialName("n") val number: Int,
    val id: String = "",
    @SerialName("t") val title: String = "",
    @SerialName("y") val year: Int = 0,
    @SerialName("d") val airDate: String = "",
    @SerialName("o") val overview: String = "",
    @SerialName("r") val rating: Double? = null,
    @SerialName("v") val votes: Long = 0,
    @SerialName("i") val still: ImageAsset? = null,
    val soon: Int? = null
)

@Serializable
data class SeasonItem(
    @SerialName("n") val number: Int,
    val eps: List<EpisodeItem> = emptyList()
)

@Serializable
data class TitleAvailability(
    val on: Int = 0,
    val h: Int = 0,
    val w: Int = 0,
    val x: Int = 0,
    val was: Int? = null
)

@Serializable
data class DownloadMeta(
    val at: String? = null,
    val ap: String? = null,
    val s: Int? = null,
    val o: Int? = null,
    val d: Int? = null,
    val n: Int? = null
)

@Serializable
data class TitleDataJson(
    val id: String,
    val row: TitleCard,
    val deep: String? = null,
    val story: String = "",
    val art: ImageAsset? = null,
    val seasons: List<SeasonItem> = emptyList(),
    val has: TitleAvailability? = null,
    val dl: DownloadMeta? = null
)

@Serializable
data class CastMember(
    val name: String,
    val part: String = "",
    val photo: ImageAsset? = null,
    val personId: String? = null
)

@Serializable
data class TrailerClip(
    val youtubeId: String,
    val title: String = "Trailer"
)

@Serializable
data class ReviewEntry(
    val author: String = "",
    val score: String = "",
    val text: String = "",
    val date: String = ""
)

@Serializable
data class TitleDetailBundle(
    val data: TitleDataJson,
    val cast: List<CastMember> = emptyList(),
    val directors: List<CastMember> = emptyList(),
    val writers: List<CastMember> = emptyList(),
    val trailers: List<TrailerClip> = emptyList(),
    val tags: List<String> = emptyList(),
    val reviews: List<ReviewEntry> = emptyList(),
    val franchiseName: String? = null,
    val franchiseSlug: String? = null,
    val similar: List<TitleCard> = emptyList()
)
