package com.zenflix.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AnimeProviderBackend {
    MIRURO,
    ANIVEXA,
    TITLE_BOUND
}

@Serializable
enum class AnimeAudio(val key: String, val label: String) {
    SUB("sub", "Sub"),
    DUB("dub", "Dub");

    companion object {
        fun fromKey(key: String?): AnimeAudio =
            if (key.equals("dub", ignoreCase = true)) DUB else SUB
    }
}

@Serializable
enum class AnimeStreamKind {
    HLS,
    DASH,
    MP4,
    EMBED
}

@Serializable
data class AnimeProviderDescriptor(
    val id: String,
    val label: String,
    val backend: AnimeProviderBackend,
    val adultOnly: Boolean = false,
    val embedOnly: Boolean = false,
    val miruroParentId: String? = null,
    val declaredLanguage: String? = null,
    val requiredCountry: String? = null,
    val multiAudio: Boolean = false,
    val shortLivedUrls: Boolean = false,
    val requiresWebView: Boolean = false,
    val supportsSub: Boolean = true,
    val supportsDub: Boolean = true,
    val isFast: Boolean = false,
    val defaultPriorityRank: Int = Int.MAX_VALUE
)

@Serializable
data class AnimeMetadataInfo(
    val anilistId: Int,
    val malId: Int? = null,
    val romajiTitle: String? = null,
    val englishTitle: String? = null,
    val nativeTitle: String? = null,
    val userPreferredTitle: String? = null,
    val synonyms: List<String> = emptyList(),
    val episodeCount: Int? = null,
    val nextAiringEpisode: Int? = null,
    val format: String? = null,
    val status: String? = null,
    val countryOfOrigin: String? = null,
    val seasonYear: Int? = null,
    val startYear: Int? = null,
    val isAdult: Boolean = false
) {
    val allTitles: List<String>
        get() = listOfNotNull(
            englishTitle,
            romajiTitle,
            userPreferredTitle,
            nativeTitle
        ).plus(synonyms)
            .map(String::trim)
            .filter(String::isNotBlank)
            .distinct()

    val expectedEpisodeCount: Int?
        get() = episodeCount?.takeIf { it > 0 }
            ?: nextAiringEpisode?.minus(1)?.takeIf { it > 0 }
}

@Serializable
data class AnimeResolvedStream(
    val providerId: String,
    val providerLabel: String,
    val url: String,
    val kind: AnimeStreamKind = AnimeStreamKind.HLS,
    val audio: AnimeAudio = AnimeAudio.SUB,
    val qualityLabel: String = "",
    val variantLabel: String? = null,
    val language: String? = null,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<SubtitleTrackDto> = emptyList(),
    val skips: List<SkipSegment> = emptyList(),
    val subtitleOffsetMs: Long = 0L,
    val playlistKey: String? = null,
    val isMultiAudio: Boolean = false,
    val isRecommended: Boolean = false
)

object AnimeProviderCatalog {

    val all: List<AnimeProviderDescriptor> = listOf(
        // 14 Miruro providers (9 native HLS + 5 iframe embeds)
        miruro("bee", "Bee", isFast = true, rank = 0),
        miruro("sun", "Sun", isFast = true, rank = 10),
        miruro("pewe", "Pewe", isFast = true, rank = 11),
        miruro("hop", "Hop", isFast = true, rank = 12),
        miruro("ally", "Ally", isFast = true, rank = 13),
        miruro("kiwi", "Kiwi", isFast = true, rank = 14),
        miruro("moo", "Moo", isFast = true, rank = 15),
        miruro("bonk", "Bonk", isFast = true, rank = 16),
        miruro("knob", "Knob", isFast = true, rank = 17),
        miruro("twin", "Twin", embedOnly = true, miruroParentId = "bonk", isFast = true, rank = 18),
        miruro("nun", "Nun", embedOnly = true, miruroParentId = "ally", rank = 60),
        miruro("bun", "Bun", embedOnly = true, miruroParentId = "bee", rank = 61),
        miruro("cog", "Cog", embedOnly = true, miruroParentId = "moo", rank = 62),
        miruro("telli", "Telli", embedOnly = true, rank = 99),

        // 28 Anivexa providers
        anivexa("anichan", "AniChan", isFast = true, rank = 1),
        anivexa("anikoto", "AniKoto", isFast = true, rank = 2),
        anivexa("animepahe", "AnimePahe", requiresWebView = true, rank = 3),
        anivexa("xfdm", "Lili (XFDM)", supportsDub = false, rank = 4),
        anivexa("anipm", "Ani.pm", isFast = true, rank = 19),
        anivexa("zoko", "Zoko", rank = 20),
        anivexa("animeonsen", "AnimeOnsen", supportsDub = false, rank = 21),
        anivexa("kaa", "KickAssAnime", multiAudio = true, rank = 22),
        anivexa("allanime", "MKissa (AllAnime)", rank = 23),
        anivexa("animekai", "AnimeKai", rank = 24),
        anivexa("anidbapp", "AniDB App", rank = 25),
        anivexa("animeheaven", "AnimeHeaven", supportsDub = false, rank = 26),
        anivexa("reanime", "ReAnime", multiAudio = true, requiresWebView = true, rank = 27),
        anivexa("anizone", "AniZone", supportsDub = false, rank = 28),
        anivexa("animegg", "AnimeGG", rank = 29),
        anivexa("anineko", "AniNeko", rank = 30),
        anivexa("2dhive", "2Dhive", rank = 31),
        anivexa("uniquestream", "UniqueStream", rank = 32),
        anivexa("rareanimes", "RareAnimes", embedOnly = true, supportsSub = false, declaredLanguage = "Hindi", rank = 40),
        anivexa("animedekho", "AnimeDekho", embedOnly = true, supportsSub = false, declaredLanguage = "Hindi", rank = 41),
        anivexa("toonhub", "ToonHub4u", embedOnly = true, supportsSub = false, declaredLanguage = "Hindi", rank = 42),
        anivexa("kartoons", "Kartoons (Hindi)", supportsSub = false, declaredLanguage = "Hindi", shortLivedUrls = true, rank = 43),
        anivexa("animekhor", "AnimeKhor", embedOnly = true, supportsDub = false, requiredCountry = "CN", rank = 44),
        anivexa("animeav1", "AnimeAV1 (Espanol)", declaredLanguage = "Spanish", rank = 45),
        anivexa("rift", "AnimeRift (Arabic)", declaredLanguage = "Arabic", rank = 46),
        anivexa("hanime", "Hanime", adultOnly = true, supportsDub = false, requiresWebView = true, rank = 80),
        anivexa("hentaihaven", "Hentai Haven", adultOnly = true, supportsDub = false, rank = 81),
        anivexa("hstream", "HStream", adultOnly = true, supportsDub = false, rank = 82),

        // 1 Title-bound provider
        AnimeProviderDescriptor(
            id = "onepace",
            label = "One Pace",
            backend = AnimeProviderBackend.TITLE_BOUND,
            isFast = true,
            defaultPriorityRank = 5
        )
    )

    private val byId = all.associateBy { it.id }

    fun find(id: String): AnimeProviderDescriptor? = byId[id.lowercase()]

    fun labelOf(id: String): String = find(id)?.label ?: id.replaceFirstChar { it.uppercase() }

    fun selectableProviders(includeAdult: Boolean): List<AnimeProviderDescriptor> =
        all.filter { includeAdult || !it.adultOnly }
            .sortedWith(compareBy<AnimeProviderDescriptor> { it.defaultPriorityRank }.thenBy { it.label })

    fun eligibleGeneralProviders(
        disabledIds: Set<String>,
        allowAdult: Boolean,
        countryOfOrigin: String?
    ): List<AnimeProviderDescriptor> {
        val disabled = disabledIds.mapTo(HashSet()) { it.lowercase() }
        return all.filter { desc ->
            if (desc.backend == AnimeProviderBackend.TITLE_BOUND) return@filter false
            if (desc.id in disabled) return@filter false
            if (desc.adultOnly && !allowAdult) return@filter false
            val reqCountry = desc.requiredCountry
            if (reqCountry != null && !countryOfOrigin.isNullOrBlank() && !reqCountry.equals(countryOfOrigin, ignoreCase = true)) {
                return@filter false
            }
            true
        }.sortedWith(compareBy<AnimeProviderDescriptor> { it.defaultPriorityRank }.thenBy { it.label })
    }

    private fun miruro(
        id: String,
        label: String,
        embedOnly: Boolean = false,
        miruroParentId: String? = null,
        isFast: Boolean = false,
        rank: Int
    ) = AnimeProviderDescriptor(
        id = id,
        label = label,
        backend = AnimeProviderBackend.MIRURO,
        embedOnly = embedOnly,
        miruroParentId = miruroParentId,
        isFast = isFast,
        defaultPriorityRank = rank
    )

    private fun anivexa(
        id: String,
        label: String,
        adultOnly: Boolean = false,
        embedOnly: Boolean = false,
        declaredLanguage: String? = null,
        requiredCountry: String? = null,
        multiAudio: Boolean = false,
        shortLivedUrls: Boolean = false,
        requiresWebView: Boolean = false,
        supportsSub: Boolean = true,
        supportsDub: Boolean = true,
        isFast: Boolean = false,
        rank: Int
    ) = AnimeProviderDescriptor(
        id = id,
        label = label,
        backend = AnimeProviderBackend.ANIVEXA,
        adultOnly = adultOnly,
        embedOnly = embedOnly,
        declaredLanguage = declaredLanguage,
        requiredCountry = requiredCountry,
        multiAudio = multiAudio,
        shortLivedUrls = shortLivedUrls,
        requiresWebView = requiresWebView,
        supportsSub = supportsSub,
        supportsDub = supportsDub,
        isFast = isFast,
        defaultPriorityRank = rank
    )
}
