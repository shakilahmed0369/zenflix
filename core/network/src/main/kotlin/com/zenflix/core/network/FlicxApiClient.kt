package com.zenflix.core.network

import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.BrowseResponse
import com.zenflix.core.model.CastResponse
import com.zenflix.core.model.CatalogInfo
import com.zenflix.core.model.DirectFileEntry
import com.zenflix.core.model.FranchiseDetail
import com.zenflix.core.model.FranchiseSummary
import com.zenflix.core.model.HasResponse
import com.zenflix.core.model.HomeFeed
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.IndexPayload
import com.zenflix.core.model.LikeResponse
import com.zenflix.core.model.NamesPayload
import com.zenflix.core.model.NextUpResponse
import com.zenflix.core.model.RowsResponse
import com.zenflix.core.model.ScheduleEntry
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleDataJson
import com.zenflix.core.model.TitleDetailBundle
import com.zenflix.core.model.TonightResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FlicxApiClient @Inject constructor(
    private val okHttp: OkHttpClient,
    private val json: Json
) {
    companion object {
        const val BASE_URL = "https://fli.cx"
    }

    private var cachedSiteConfig: SiteConfig? = null

    suspend fun getCatalogInfo(): CatalogInfo = getJson("$BASE_URL/api/catalog")

    suspend fun getHomeFeed(): HomeFeed = coroutineScope {
        val html = getText("$BASE_URL/")
        val siteCfg = HtmlCatalogParser.parseSiteConfig(html)
        cachedSiteConfig = siteCfg

        val (rawFeed, ids) = HtmlCatalogParser.parseHomeFeed(html)
        val rowMap = if (ids.isNotEmpty()) {
            fetchRowsParallel(ids).associateBy { it.id }
        } else {
            emptyMap()
        }

        val resolvedHero = rawFeed.heroItems.mapNotNull { rowMap[it.id] }
        val resolvedRails = rawFeed.rails.mapNotNull { rail ->
            val resolvedItems = rail.items.mapNotNull { rowMap[it.id] }
            if (resolvedItems.isEmpty()) null else rail.copy(items = resolvedItems)
        }
        val resolvedSpotlight = rawFeed.spotlight?.let { rowMap[it.id] }

        HomeFeed(
            heroItems = resolvedHero,
            rails = resolvedRails,
            spotlight = resolvedSpotlight,
            genres = rawFeed.genres
        )
    }

    suspend fun getIndexAndNames(): Pair<IndexPayload, NamesPayload?> {
        val cfg = cachedSiteConfig ?: run {
            val html = getText("$BASE_URL/")
            HtmlCatalogParser.parseSiteConfig(html).also { cachedSiteConfig = it }
        }
        val idxPath = cfg.indexPath ?: return IndexPayload() to null
        val indexPayload: IndexPayload = getJson("$BASE_URL$idxPath")
        val namesPayload = cfg.namesPath?.let { path ->
            runCatching { getJson<NamesPayload>("$BASE_URL$path") }.getOrNull()
        }
        return indexPayload to namesPayload
    }

    suspend fun browse(filter: BrowseFilter, offset: Int = 0, size: Int = 40): BrowseResponse {
        val urlBuilder = "$BASE_URL/api/browse".toHttpUrl().newBuilder()
            .addQueryParameter("offset", offset.toString())
            .addQueryParameter("size", size.toString())

        appendFilterParams(urlBuilder, filter)

        return getJson(urlBuilder.build().toString())
    }

    suspend fun search(
        query: String,
        offset: Int = 0,
        size: Int = 40,
        includePeople: Boolean = true,
        filter: BrowseFilter? = null
    ): BrowseResponse {
        val urlBuilder = "$BASE_URL/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim().lowercase())
            .addQueryParameter("offset", offset.toString())
            .addQueryParameter("size", size.toString())
        if (includePeople) urlBuilder.addQueryParameter("who", "1")
        if (filter != null) {
            appendFilterParams(urlBuilder, filter)
        }
        return getJson(urlBuilder.build().toString())
    }

    private fun appendFilterParams(urlBuilder: okhttp3.HttpUrl.Builder, filter: BrowseFilter) {
        if (filter.playableOnly && !filter.cat.equals("anime", ignoreCase = true)) {
            urlBuilder.addQueryParameter("play", "1")
        }
        if (filter.type.isNotBlank()) urlBuilder.addQueryParameter("type", filter.type)
        if (filter.cat.isNotBlank()) urlBuilder.addQueryParameter("cat", filter.cat)
        if (filter.genre.isNotBlank()) urlBuilder.addQueryParameter("genre", filter.genre)
        if (filter.year.isNotBlank()) urlBuilder.addQueryParameter("year", filter.year)
        if (filter.minRating.isNotBlank()) urlBuilder.addQueryParameter("min", filter.minRating)
        if (filter.len.isNotBlank()) urlBuilder.addQueryParameter("len", filter.len)
        if (filter.country.isNotBlank()) urlBuilder.addQueryParameter("country", filter.country)
        if (filter.lang.isNotBlank()) urlBuilder.addQueryParameter("lang", filter.lang)
        if (filter.service.isNotBlank()) urlBuilder.addQueryParameter("on", filter.service)
        if (filter.status.isNotBlank()) urlBuilder.addQueryParameter("status", filter.status)
        if (filter.award.isNotBlank()) urlBuilder.addQueryParameter("award", filter.award)
        if (filter.letter.isNotBlank()) urlBuilder.addQueryParameter("letter", filter.letter)
        if (filter.topic.isNotBlank()) urlBuilder.addQueryParameter("topic", filter.topic)
        if (filter.sort.isNotBlank()) urlBuilder.addQueryParameter("sort", filter.sort)
    }

    suspend fun getRows(ids: List<String>): RowsResponse {
        if (ids.isEmpty()) return RowsResponse()
        return getJson("$BASE_URL/api/rows?ids=${ids.joinToString(",")}")
    }

    suspend fun getHas(ids: List<String>): HasResponse {
        if (ids.isEmpty()) return HasResponse()
        return getJson("$BASE_URL/api/has?ids=${ids.joinToString(",")}")
    }

    suspend fun getTitleJson(id: String): TitleDataJson =
        getJson("$BASE_URL/data/t/$id.json")

    suspend fun getCast(id: String): CastResponse =
        getJson("$BASE_URL/api/cast?id=$id")

    suspend fun getTitleDetailBundle(id: String): TitleDetailBundle = coroutineScope {
        val dataDeferred = async { getTitleJson(id) }
        val castDeferred = async { runCatching { getCast(id) }.getOrNull() }
        val htmlDeferred = async { runCatching { getText("$BASE_URL/title/$id/") }.getOrNull() }

        val data = dataDeferred.await()
        val castResp = castDeferred.await()
        val extras = htmlDeferred.await()?.let { HtmlCatalogParser.parseTitleExtras(it) } ?: TitlePageExtras()

        val similarRows = if (extras.similarIds.isNotEmpty()) {
            runCatching { getRows(extras.similarIds.take(20)).rows }.getOrDefault(emptyList())
        } else {
            runCatching {
                val like = getLike(listOf(id to 2))
                if (data.row.isSeries) like.tv else like.movie
            }.getOrDefault(emptyList())
        }

        TitleDetailBundle(
            data = data,
            cast = castResp?.cast.orEmpty(),
            trailers = extras.trailers,
            tags = extras.tags,
            reviews = extras.reviews,
            franchiseName = extras.franchiseName,
            franchiseSlug = extras.franchiseSlug,
            similar = similarRows
        )
    }

    suspend fun getLike(seeds: List<Pair<String, Int>>): LikeResponse {
        val encoded = seeds.joinToString(",") { "${it.first}:${it.second}" }
        return getJson("$BASE_URL/api/like?ids=$encoded")
    }

    suspend fun getNext(id: String, kidAge: Int? = null): NextUpResponse {
        val url = "$BASE_URL/api/next?id=$id" + (kidAge?.let { "&age=$it" } ?: "")
        return getJson(url)
    }

    suspend fun getTonight(
        mood: String = "",
        maxMinutes: Int? = null,
        seedIds: List<Pair<String, Int>> = emptyList(),
        listIds: List<String> = emptyList()
    ): TonightResponse {
        val url = "$BASE_URL/api/tonight".toHttpUrl().newBuilder().apply {
            if (mood.isNotBlank()) addQueryParameter("mood", mood)
            if (maxMinutes != null && maxMinutes > 0) addQueryParameter("max", maxMinutes.toString())
            if (seedIds.isNotEmpty()) addQueryParameter("ids", seedIds.joinToString(",") { "${it.first}:${it.second}" })
            if (listIds.isNotEmpty()) addQueryParameter("list", listIds.joinToString(","))
        }.build().toString()
        return getJson(url)
    }

    suspend fun getSchedule(): List<ScheduleEntry> {
        val raw = getText("$BASE_URL/data/schedule.json")
        val root = json.parseToJsonElement(raw).jsonObject
        val rows = root["rows"]?.jsonArray?.mapNotNull {
            runCatching { json.decodeFromJsonElement(TitleCard.serializer(), it) }.getOrNull()
        }.orEmpty()
        val list = root["list"]?.jsonArray.orEmpty()
        val kinds = listOf("episode", "anime", "theatre", "digital")

        return list.mapNotNull { elem ->
            val arr = elem as? JsonArray ?: return@mapNotNull null
            val rowIdx = arr.getOrNull(0)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            val kindIdx = arr.getOrNull(1)?.jsonPrimitive?.intOrNull ?: 0
            val timeElem = arr.getOrNull(2) as? JsonPrimitive
            val s = arr.getOrNull(3)?.jsonPrimitive?.intOrNull ?: 0
            val e = arr.getOrNull(4)?.jsonPrimitive?.intOrNull ?: 0
            val epName = arr.getOrNull(5)?.jsonPrimitive?.content.orEmpty()
            val row = rows.getOrNull(rowIdx) ?: return@mapNotNull null

            val dateStr = if (timeElem?.isString == true) timeElem.content else null
            val timestamp = if (timeElem != null && !timeElem.isString) timeElem.longOrNull ?: 0L else 0L

            ScheduleEntry(
                title = row,
                kind = kinds.getOrElse(kindIdx) { "episode" },
                timestampSec = timestamp,
                dateStr = dateStr,
                season = s,
                episode = e,
                episodeName = epName
            )
        }
    }

    suspend fun getFranchises(): List<FranchiseSummary> {
        val html = getText("$BASE_URL/franchises/")
        return HtmlCatalogParser.parseFranchises(html)
    }

    suspend fun getFranchiseDetail(slug: String): FranchiseDetail {
        val html = getText("$BASE_URL/franchise/$slug/")
        val (name, ids) = HtmlCatalogParser.parseFranchiseDetail(slug, html)
        val rows = fetchRowsParallel(ids)
        return FranchiseDetail(slug = slug, name = name, titles = rows)
    }

    suspend fun getPersonFilmography(personId: String): Pair<String, List<TitleCard>> {
        val html = getText("$BASE_URL/person/$personId/")
        val (name, ids) = HtmlCatalogParser.parsePersonIds(html)
        val rows = fetchRowsParallel(ids)
        return name to rows
    }

    private suspend fun fetchRowsParallel(ids: List<String>): List<TitleCard> = coroutineScope {
        if (ids.isEmpty()) return@coroutineScope emptyList()
        ids.chunked(100).map { chunk ->
            async { runCatching { getRows(chunk).rows }.getOrDefault(emptyList()) }
        }.awaitAll().flatten()
    }

    suspend fun getDirectFilesByTitleId(titleId: String): List<DirectFileEntry> {
        val url = "$BASE_URL/api/files?id=$titleId"
        val html = getText(url)
        return HtmlCatalogParser.parseFilesDirectory("https://a.111477.xyz/", html)
    }

    suspend fun getDirectFilesAtDirectory(dirUrl: String): List<DirectFileEntry> {
        val html = getText(dirUrl)
        return HtmlCatalogParser.parseFilesDirectory(dirUrl, html)
    }

    private suspend inline fun <reified T> getJson(url: String): T {
        val body = getText(url)
        return json.decodeFromString(body)
    }

    private suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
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
}
