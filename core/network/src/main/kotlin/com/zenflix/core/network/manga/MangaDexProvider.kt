package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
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

    private suspend fun fetchList(
        page: Int,
        allowAdult: Boolean,
        extra: String,
        preferredLanguage: String
    ): List<MangaCard> =
        onIo {
            val ratings = buildString {
                append("contentRating%5B%5D=safe&contentRating%5B%5D=suggestive")
                if (allowAdult) {
                    append("&contentRating%5B%5D=erotica&contentRating%5B%5D=pornographic")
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
    }
}
