package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.model.normalizeMangaGenreToken
import com.zenflix.core.network.di.MangaOkHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AsuraScansProvider @Inject constructor(
    @MangaOkHttp private val client: OkHttpClient,
    private val json: Json
) : MangaSourceProvider {

    override val id: String = "asurascans"

    internal var baseUrl: String = "https://asurascans.com"

    private val apiBase: String get() = "$baseUrl/api"
    private val apiHeaders: Map<String, String>
        get() = mapOf(
            "Accept" to "application/json",
            "Referer" to "$baseUrl/",
            "User-Agent" to MangaHttp.MOBILE_UA
        )
    private val imageHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(page, allowAdult, "sort=popular&order=desc")

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(page, allowAdult, "sort=latest&order=desc")

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(page, allowAdult, "search=${MangaHttp.enc(query)}")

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
            params += "search=${MangaHttp.enc(trimmed)}"
        }
        when (filter.format) {
            MangaFormatFilter.ALL -> Unit
            MangaFormatFilter.MANGA -> params += "type=manga"
            MangaFormatFilter.MANHWA -> params += "type=manhwa"
            MangaFormatFilter.MANHUA -> params += "type=manhua"
        }
        if (filter.status != MangaStatusFilter.ANY && filter.status.asuraValue.isNotBlank()) {
            params += "status=${filter.status.asuraValue}"
        }
        if (filter.genres.isNotEmpty()) {
            val slugs = filter.genres.joinToString(",") { normalizeMangaGenreToken(it) }
            params += "genres=${MangaHttp.enc(slugs)}"
        }
        val sortParam = when (filter.sort) {
            MangaSort.LATEST -> "latest"
            MangaSort.RATING -> "rating"
            else -> "popular"
        }
        params += "sort=$sortParam&order=desc"
        return fetchList(page, allowAdult, params.joinToString("&"))
    }

    private suspend fun fetchList(page: Int, allowAdult: Boolean, extra: String): List<MangaCard> =
        onIo {
            val url = buildString {
                append(apiBase).append("/series?limit=").append(PAGE_SIZE)
                append("&offset=").append(page * PAGE_SIZE)
                if (extra.isNotBlank()) append("&").append(extra)
            }
            val root = MangaHttp.getJson(client, json, url, apiHeaders, MangaHttp.MOBILE_UA).asObj()
            root.arr("data")?.mapNotNull { parseCard(it as? JsonObject) }.orEmpty()
        }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail = onIo {
        val detailRoot = MangaHttp.getJson(
            client, json, "$apiBase/series/${MangaHttp.enc(card.sourceId)}", apiHeaders, MangaHttp.MOBILE_UA
        ).asObj()
        val dataObj = detailRoot.obj("data")
        val series = dataObj?.obj("series") ?: detailRoot.obj("series") ?: dataObj ?: detailRoot
        val parsedCard = parseCard(series) ?: card
        val chaptersRoot = MangaHttp.getJson(
            client, json, "$apiBase/series/${MangaHttp.enc(card.sourceId)}/chapters", apiHeaders, MangaHttp.MOBILE_UA
        ).asObj()
        val slug = parsedCard.sourceId
        val chapters = chaptersRoot.arr("data")
            ?.mapNotNull { parseChapter(it as? JsonObject, slug) }
            .orEmpty()
            .let { MangaParse.sortChapters(it) }
        MangaDetail(
            card = parsedCard,
            description = MangaParse.html(series.str("description")),
            author = listOfNotNull(series.str("author"), series.str("artist")).distinct().joinToString(", ").ifBlank { null },
            artist = series.str("artist"),
            genres = parseGenres(series),
            status = series.str("status") ?: parsedCard.status,
            format = parsedCard.format,
            year = series.int("release_year") ?: parsedCard.year,
            rating = series.dbl("rating") ?: parsedCard.rating,
            chapters = chapters
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val (slug, number) = splitChapterId(chapter.sourceId)
        val url = "$apiBase/series/${MangaHttp.enc(slug)}/chapters/${MangaHttp.enc(number)}"
        val root = MangaHttp.getJson(client, json, url, apiHeaders, MangaHttp.MOBILE_UA).asObj()
        val chObj = root.obj("data")?.obj("chapter")
        val pages = (chObj?.get("pages") as? JsonArray)?.mapNotNull { pageEl ->
            val obj = pageEl as? JsonObject ?: return@mapNotNull null
            val pageUrl = obj.str("url") ?: return@mapNotNull null
            MangaPage(
                url = pageUrl,
                headers = imageHeaders,
                width = obj.int("width"),
                height = obj.int("height")
            )
        }.orEmpty()
        if (pages.isEmpty()) {
            val gate = root.obj("data").str("access_gate")
            error(gate?.takeIf { it.isNotBlank() } ?: "Asura Scans returned no pages for this chapter")
        }
        MangaChapterPages(chapter = chapter, pages = pages)
    }

    private fun parseCard(obj: JsonObject?): MangaCard? {
        val slug = obj.str("slug") ?: return null
        val title = obj.str("title") ?: return null
        val cover = MangaParse.absolute(baseUrl, obj.str("cover"))
        val latestNumber = (obj?.get("latest_chapters") as? JsonArray)
            ?.firstOrNull()
            ?.asObj()
            ?.str("number")
        val latestSlug = (obj?.get("latest_chapters") as? JsonArray)
            ?.firstOrNull()
            ?.asObj()
            ?.str("slug")
        val latestLabel = latestNumber?.takeIf { it.isNotBlank() }?.let { "Ch. $it" }
            ?: latestSlug?.takeIf { it.isNotBlank() }
        return MangaCard(
            providerId = id,
            sourceId = slug,
            title = title,
            coverUrl = cover,
            coverHeaders = if (cover != null) imageHeaders else emptyMap(),
            author = obj.str("author") ?: obj.str("artist"),
            status = obj.str("status"),
            format = MangaProviderCatalog.formatFromRaw(obj.str("type")).let {
                if (it == MangaFormat.UNKNOWN) MangaFormat.MANHWA else it
            },
            latestChapter = latestLabel,
            rating = obj.dbl("rating"),
            year = obj.int("release_year"),
            tags = parseGenres(obj)
        )
    }

    private fun parseGenres(obj: JsonObject?): List<String> =
        (obj?.get("genres") as? JsonArray)?.mapNotNull { genreEl ->
            when (genreEl) {
                is JsonObject -> genreEl.str("name")
                else -> genreEl.textValue()
            }
        }.orEmpty().distinct()

    private fun parseChapter(obj: JsonObject?, slug: String): MangaChapter? {
        if (obj == null) return null
        if (obj.bool("is_premium") == true) return null
        val rawNumber = obj.str("number") ?: return null
        val numberLabel = MangaParse.cleanNumberLabel(rawNumber)
        if (numberLabel.isBlank()) return null
        return MangaChapter(
            providerId = id,
            sourceId = "$slug~$numberLabel",
            title = "Chapter $numberLabel",
            number = numberLabel.toDoubleOrNull(),
            numberLabel = numberLabel,
            publishedAt = MangaParse.isoMillis(obj.str("published_at") ?: obj.str("publishedAt")),
            pageCount = obj.int("page_count") ?: obj.int("pageCount")
        )
    }

    private fun splitChapterId(sourceId: String): Pair<String, String> {
        val sep = sourceId.indexOf('~')
        if (sep <= 0 || sep >= sourceId.lastIndex) {
            error("Invalid Asura Scans chapter id")
        }
        return sourceId.substring(0, sep) to sourceId.substring(sep + 1)
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}
