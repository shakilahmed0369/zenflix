package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDemographicFilter
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.model.isExplicitAdultMangaGenre
import com.zenflix.core.model.normalizeMangaGenreToken
import com.zenflix.core.network.di.MangaOkHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaDexProvider @Inject constructor(
    @MangaOkHttp private val client: OkHttpClient,
    private val json: Json
) : MangaSourceProvider {

    override val id: String = "mangadex"

    internal var baseUrl: String = "https://api.mangadex.org"
    internal var uploadsUrl: String = "https://uploads.mangadex.org"

    private val apiHeaders = mapOf(
        "Accept" to "application/json",
        "User-Agent" to MangaHttp.API_UA
    )
    private val imageHeaders = mapOf(
        "Referer" to "https://mangadex.org/",
        "User-Agent" to MangaHttp.API_UA
    )

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> =
        popular(page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun popular(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        fetchList(page, allowAdult, "order%5BfollowedCount%5D=desc", preferredLanguage)

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> =
        latest(page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun latest(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        fetchList(page, allowAdult, "order%5BlatestUploadedChapter%5D=desc", preferredLanguage)

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> =
        search(query, page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun search(query: String, page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        fetchList(
            page = page,
            allowAdult = allowAdult,
            extra = "title=${MangaHttp.enc(query)}&order%5Brelevance%5D=desc",
            preferredLanguage = preferredLanguage
        )

    override suspend fun discover(
        filter: MangaSearchFilter,
        query: String,
        page: Int,
        allowAdult: Boolean,
        preferredLanguage: String
    ): List<MangaCard> {
        val params = mutableListOf<String>()
        val trimmed = query.trim()
        if (trimmed.isNotEmpty()) {
            params += "title=${MangaHttp.enc(trimmed)}"
        }
        when (filter.format) {
            MangaFormatFilter.ALL -> Unit
            MangaFormatFilter.MANGA -> params += "originalLanguage%5B%5D=ja"
            MangaFormatFilter.MANHWA -> params += "originalLanguage%5B%5D=ko"
            MangaFormatFilter.MANHUA -> {
                params += "originalLanguage%5B%5D=zh"
                params += "originalLanguage%5B%5D=zh-hk"
            }
        }
        val nonExplicitGenres = filter.genres.filterNot { isExplicitAdultMangaGenre(it) }
        val explicitOnly = allowAdult && filter.genres.any { isExplicitAdultMangaGenre(it) }
        val tagIds = nonExplicitGenres.mapNotNull { TAG_UUIDS[normalizeMangaGenreToken(it)] }.distinct()
        if (tagIds.isNotEmpty()) {
            params += "includedTagsMode=AND"
            tagIds.forEach { id -> params += "includedTags%5B%5D=$id" }
        }
        if (filter.status != MangaStatusFilter.ANY) {
            params += "status%5B%5D=${filter.status.mangadexValue}"
        }
        if (filter.demographic != MangaDemographicFilter.ANY) {
            params += "publicationDemographic%5B%5D=${filter.demographic.apiValue}"
        }
        filter.year?.let { params += "year=$it" }
        params += when {
            trimmed.isNotEmpty() && filter.sort == MangaSort.POPULAR -> "order%5Brelevance%5D=desc"
            filter.sort == MangaSort.POPULAR -> "order%5BfollowedCount%5D=desc"
            filter.sort == MangaSort.LATEST -> "order%5BlatestUploadedChapter%5D=desc"
            filter.sort == MangaSort.RATING -> "order%5Brating%5D=desc"
            filter.sort == MangaSort.NEWEST -> "order%5Byear%5D=desc"
            filter.sort == MangaSort.TITLE_AZ -> "order%5Btitle%5D=asc"
            else -> "order%5BfollowedCount%5D=desc"
        }
        return fetchList(
            page = page,
            allowAdult = allowAdult,
            extra = params.joinToString("&"),
            preferredLanguage = preferredLanguage,
            explicitOnly = explicitOnly
        )
    }

    private suspend fun fetchList(
        page: Int,
        allowAdult: Boolean,
        extra: String,
        preferredLanguage: String,
        explicitOnly: Boolean = false
    ): List<MangaCard> =
        onIo {
            val ratings = buildString {
                if (explicitOnly && allowAdult) {
                    append("contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic")
                } else {
                    append("contentRating%5B%5D=safe&contentRating%5B%5D=suggestive")
                    if (allowAdult) {
                        append("&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic")
                    }
                }
            }
            val langQuery = MangaLanguageCatalog.apiQueryCodes(preferredLanguage)
                .joinToString("&") { "availableTranslatedLanguage%5B%5D=${MangaHttp.enc(it)}" }
            val url = buildString {
                append(baseUrl)
                append("/manga?limit=").append(PAGE_SIZE)
                append("&offset=").append(page * PAGE_SIZE)
                append("&includes%5B%5D=cover_art&includes%5B%5D=author")
                append("&hasAvailableChapters=true&")
                append(ratings)
                if (langQuery.isNotBlank()) append("&").append(langQuery)
                if (extra.isNotBlank()) append("&").append(extra)
            }
            val root = MangaHttp.getJson(client, json, url, apiHeaders, MangaHttp.API_UA).asObj()
            root.arr("data")?.mapNotNull { parseCard(it.asObj(), preferredLanguage) }.orEmpty()
        }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail =
        getDetail(card, allowAdult, MangaLanguageCatalog.DEFAULT, fallbackIfEmpty = true)

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean, preferredLanguage: String): MangaDetail =
        getDetail(card, allowAdult, preferredLanguage, fallbackIfEmpty = true)

    override suspend fun getDetail(
        card: MangaCard,
        allowAdult: Boolean,
        preferredLanguage: String,
        fallbackIfEmpty: Boolean
    ): MangaDetail = onIo {
        val detailUrl = "$baseUrl/manga/${card.sourceId}" +
            "?includes%5B%5D=cover_art&includes%5B%5D=author&includes%5B%5D=artist"
        val detailRoot = MangaHttp.getJson(client, json, detailUrl, apiHeaders, MangaHttp.API_UA).asObj()
        val data = detailRoot.obj("data") ?: error("MangaDex title not found")
        val attrs = data.obj("attributes") ?: error("MangaDex title metadata missing")
        val parsedCard = parseCard(data, preferredLanguage) ?: card

        val ratings = buildString {
            append("contentRating%5B%5D=safe&contentRating%5B%5D=suggestive")
            if (allowAdult) {
                append("&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic")
            }
        }
        val langCodes = MangaLanguageCatalog.apiQueryCodes(preferredLanguage)
        suspend fun fetchChapters(filterLangs: List<String>): List<MangaChapter> {
            val langQuery = filterLangs.joinToString("&") { "translatedLanguage%5B%5D=${MangaHttp.enc(it)}" }
            val feedUrl = buildString {
                append("$baseUrl/manga/${card.sourceId}/feed?limit=500")
                if (langQuery.isNotBlank()) append("&").append(langQuery)
                append("&order%5Bchapter%5D=asc&order%5Bvolume%5D=asc&includes%5B%5D=scanlation_group&")
                append(ratings)
            }
            val feedRoot = MangaHttp.getJson(client, json, feedUrl, apiHeaders, MangaHttp.API_UA).asObj()
            return feedRoot.arr("data")
                ?.mapNotNull { parseChapter(it.asObj()) }
                .orEmpty()
        }

        // Prefer the requested language(s) so large series aren't truncated, and fall back to all
        // languages automatically when the selected language has zero chapters and fallback is enabled.
        val primaryChapters = fetchChapters(langCodes)
        val rawChapters = if (fallbackIfEmpty && primaryChapters.isEmpty() && langCodes.isNotEmpty()) {
            fetchChapters(emptyList())
        } else {
            primaryChapters
        }
        val chapters = rawChapters.sortedWith(
            compareBy<MangaChapter>(
                { it.number ?: Double.MAX_VALUE },
                { it.publishedAt ?: Long.MAX_VALUE },
                { it.title }
            )
        )

        val tags = parseTags(attrs, preferredLanguage)
        val description = localized(attrs.obj("description"), preferredLanguage).orEmpty()
        val availableFromAttrs = attrs.arr("availableTranslatedLanguages")
            ?.mapNotNull { it.textValue()?.trim()?.lowercase()?.takeIf(String::isNotBlank) }
            .orEmpty()
        val availableLanguages = (availableFromAttrs + chapters.map { it.language.lowercase() })
            .filter { it.isNotBlank() }
            .distinct()
        MangaDetail(
            card = parsedCard,
            description = description,
            author = parsedCard.author,
            artist = relationshipName(data, "artist"),
            genres = tags,
            status = attrs.str("status") ?: parsedCard.status,
            format = parsedCard.format,
            year = attrs.int("year") ?: parsedCard.year,
            rating = parsedCard.rating,
            chapters = chapters,
            availableLanguages = availableLanguages
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val url = "$baseUrl/at-home/server/${chapter.sourceId}"
        val root = MangaHttp.getJson(client, json, url, apiHeaders, MangaHttp.API_UA).asObj()
        val base = root.str("baseUrl") ?: error("MangaDex page server unavailable")
        val hash = root.obj("chapter").str("hash") ?: error("MangaDex chapter payload missing")
        val pages = root.obj("chapter").arr("data")?.mapNotNull { it.textValue() }.orEmpty()
            .ifEmpty { root.obj("chapter").arr("dataSaver")?.mapNotNull { it.textValue() }.orEmpty() }
        if (pages.isEmpty()) error("MangaDex returned no pages for this chapter")
        MangaChapterPages(
            chapter = chapter,
            pages = pages.map { file ->
                MangaPage(url = "$base/data/$hash/$file", headers = imageHeaders)
            }
        )
    }

    private fun parseCard(obj: JsonObject?, preferredLanguage: String): MangaCard? {
        val mangaId = obj.str("id") ?: return null
        val attrs = obj.obj("attributes") ?: return null
        val title = extractTitle(attrs, preferredLanguage) ?: return null
        var coverFile: String? = null
        var author: String? = null
        (obj?.get("relationships") as? JsonArray)?.forEach { relEl ->
            val rel = relEl.asObj() ?: return@forEach
            when (rel.str("type")) {
                "cover_art" -> coverFile = rel.obj("attributes").str("fileName")
                "author" -> if (author == null) author = rel.obj("attributes").str("name")
            }
        }
        val coverUrl = coverFile?.let { "$uploadsUrl/covers/$mangaId/$it.512.jpg" }
        return MangaCard(
            providerId = id,
            sourceId = mangaId,
            title = title,
            coverUrl = coverUrl,
            coverHeaders = if (coverUrl != null) imageHeaders else emptyMap(),
            author = author,
            status = attrs.str("status"),
            format = MangaProviderCatalog.formatFromOriginalLanguage(attrs.str("originalLanguage")),
            year = attrs.int("year"),
            tags = parseTags(attrs, preferredLanguage)
        )
    }

    private fun parseChapter(obj: JsonObject?): MangaChapter? {
        val chapterId = obj.str("id") ?: return null
        val attrs = obj.obj("attributes") ?: return null
        if (attrs.str("externalUrl") != null) return null
        val rawNumber = attrs.str("chapter")
        val numberLabel = MangaParse.cleanNumberLabel(rawNumber)
        val extraTitle = attrs.str("title")
        val title = if (numberLabel.isBlank()) {
            extraTitle?.takeIf { it.isNotBlank() } ?: "Oneshot"
        } else {
            MangaParse.chapterTitle(numberLabel, extraTitle)
        }
        val group = (obj?.get("relationships") as? JsonArray)
            ?.firstOrNull { it.asObj().str("type") == "scanlation_group" }
            ?.asObj()
            ?.obj("attributes")
            ?.str("name")
        val language = attrs.str("translatedLanguage")?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: "en"
        return MangaChapter(
            providerId = id,
            sourceId = chapterId,
            title = title,
            number = rawNumber?.toDoubleOrNull(),
            numberLabel = numberLabel,
            publishedAt = MangaParse.isoMillis(attrs.str("publishAt") ?: attrs.str("readableAt")),
            pageCount = attrs.int("pages"),
            scanlationGroup = group,
            language = language
        )
    }

    private fun relationshipName(mangaData: JsonObject?, type: String): String? =
        (mangaData?.get("relationships") as? JsonArray)
            ?.mapNotNull { relEl ->
                val rel = relEl.asObj() ?: return@mapNotNull null
                if (rel.str("type") == type) rel.obj("attributes").str("name") else null
            }
            ?.takeIf { it.isNotEmpty() }
            ?.joinToString(", ")

    private fun extractTitle(attrs: JsonObject, preferredLanguage: String): String? {
        localized(attrs.obj("title"), preferredLanguage)?.let { return it }
        val altTitles = attrs["altTitles"] as? JsonArray
        for (lang in MangaLanguageCatalog.localizationPriority(preferredLanguage)) {
            altTitles?.forEach { alt ->
                (alt as? JsonObject)?.str(lang)?.let { return it }
            }
        }
        altTitles?.forEach { alt ->
            localized(alt as? JsonObject, preferredLanguage)?.let { return it }
        }
        return null
    }

    private fun localized(map: JsonObject?, preferredLanguage: String): String? {
        if (map == null) return null
        for (lang in MangaLanguageCatalog.localizationPriority(preferredLanguage)) {
            map.str(lang)?.let { return it }
        }
        map.values.forEach { value -> value.textValue()?.let { return it } }
        return null
    }

    private fun parseTags(attrs: JsonObject?, preferredLanguage: String): List<String> {
        val tags = attrs?.get("tags") as? JsonArray ?: return emptyList()
        return tags.mapNotNull { tagEl ->
            val attrsObj = tagEl.asObj()?.obj("attributes") ?: return@mapNotNull null
            localized(attrsObj.obj("name"), preferredLanguage)
        }.distinct()
    }

    private companion object {
        const val PAGE_SIZE = 24
        val TAG_UUIDS: Map<String, String> = mapOf(
            "oneshot" to "0234a31e-a729-4e28-9d6a-3f87c4966b9e",
            "thriller" to "07251805-a27e-4d59-b488-f0bfbec15168",
            "award-winning" to "0a39b5a1-b235-4886-a747-1d05d216532d",
            "reincarnation" to "0bc90acb-ccc1-44ca-a34a-b9f3a73259d0",
            "sci-fi" to "256c8bd9-4904-4360-bf4f-508a76d67183",
            "science-fiction" to "256c8bd9-4904-4360-bf4f-508a76d67183",
            "time-travel" to "292e862b-2d17-4062-90a2-0356caa4ae27",
            "historical" to "33771934-028e-4cb3-8744-691e866a923e",
            "monsters" to "36fd93ea-e8b8-445e-b836-358f02b3d33d",
            "action" to "391b0423-d847-456f-aff0-8b0cfc03066b",
            "demons" to "39730448-9a5f-48a2-85b0-a70db87b1233",
            "psychological" to "3b60b75c-a2d7-4860-ab56-05f391bb889c",
            "long-strip" to "3e2b8dae-350e-4ab8-a8ce-016e844b9f0d",
            "romance" to "423e2eae-a7a2-4a8b-ac03-a835146271d",
            "ninja" to "489dd859-9b61-4c37-af75-5b18e88daafc",
            "comedy" to "4d32cc48-9f00-4cca-9b5a-a839f0764984",
            "mecha" to "50880a9d-5440-4732-9afb-8f457127e836",
            "boys-love" to "5920b825-4181-4a17-beeb-9918b0ff7a30",
            "yaoi" to "5920b825-4181-4a17-beeb-9918b0ff7a30",
            "crime" to "5ca48985-9a9d-4bd8-be29-80dc0303db72",
            "survival" to "5fff9cde-849c-4d78-aab0-0d52b2ee1d25",
            "reverse-harem" to "65761a2a-415e-47f3-bef2-a9dababba7a6",
            "sports" to "69964a64-2f90-4d33-beeb-f3ed2875eb4c",
            "sport" to "69964a64-2f90-4d33-beeb-f3ed2875eb4c",
            "martial-arts" to "799c202e-7daa-44eb-9cf7-8a3c0441531e",
            "samurai" to "81183756-1453-4c81-aa9e-f6e1b63be016",
            "magical-girls" to "81c836c9-914a-4eca-981a-560dad663e73",
            "mahou-shoujo" to "81c836c9-914a-4eca-981a-560dad663e73",
            "adventure" to "87cc87cd-a395-47af-b27a-93258283bbc6",
            "virtual-reality" to "8c86611e-fab7-4986-9dec-d1a2f44acdd5",
            "office-workers" to "92d6d951-ca5e-429c-ac78-451071cbf064",
            "video-games" to "9438db5a-7e2a-4ac0-b39e-e0d95a34b8a8",
            "post-apocalyptic" to "9467335a-1b83-4497-9231-765337a00b96",
            "magic" to "a1f53773-c69a-4ce5-8cab-fffcd90b1565",
            "girls-love" to "a3c67850-4684-404e-9b7f-c69850ee5da6",
            "yuri" to "a3c67850-4684-404e-9b7f-c69850ee5da6",
            "harem" to "aafb99c1-7f60-43fa-b75f-fc9502ce29c7",
            "military" to "ac72833b-c4e9-4878-b9db-6c8a4a99444a",
            "wuxia" to "acc803a4-c95a-4c22-86fc-eb6b582d82a2",
            "isekai" to "ace04997-f6bd-436e-b261-779182193d3d",
            "doujinshi" to "b13b2a48-c720-44a9-9c77-39c9979373fb",
            "gore" to "b29d6a3d-1569-4e7a-8caf-7557bc92cd5d",
            "drama" to "b9af3a63-f058-46de-a9a0-e0c13906197a",
            "medical" to "c8cbe35b-1b2b-4a3f-9c37-db84c4514856",
            "school-life" to "caaa44eb-cd40-4177-b930-79d3ef2afe87",
            "horror" to "cdad7e68-1419-41dd-bdce-27753074a640",
            "fantasy" to "cdc58593-87dd-415e-bbc0-2ec27bf404cc",
            "villainess" to "d14322ac-4d6f-4e9b-afd9-629d5f4d8a41",
            "vampires" to "d7d1730f-6eb0-4ba6-9437-602cac38664c",
            "police" to "df33b754-73a3-4c54-80e6-1a74a8058539",
            "slice-of-life" to "e5301a23-ebd9-49dd-a0cb-2add944c7fe9",
            "cooking" to "ea2bc92d-1c26-4930-9b7c-d5c0dc1b6869",
            "supernatural" to "eabc5b4c-6aff-42f3-b657-3e90cbd00b75",
            "mystery" to "ee968100-4191-4968-93d3-f82d72be7e46",
            "adaptation" to "f4122d1c-3b44-44d0-9936-ff7502c39ad3",
            "music" to "f42fbf9e-188a-447b-9fdc-f19dc1e4d685",
            "full-color" to "f5ba408b-0e7a-484d-8d49-4e9125ac96de",
            "tragedy" to "f8f62932-27da-4fe4-8ee1-6779a8c5edba"
        )
    }
}
