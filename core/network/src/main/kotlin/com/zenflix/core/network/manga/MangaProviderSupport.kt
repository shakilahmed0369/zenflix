package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.network.anime.AnimeHttp
import com.zenflix.core.network.anime.AnimeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.OkHttpClient
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

interface MangaSourceProvider {
    val id: String

    suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> = emptyList()

    suspend fun popular(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        popular(page, allowAdult)

    suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> = emptyList()

    suspend fun latest(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        latest(page, allowAdult)

    suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> = emptyList()

    suspend fun search(query: String, page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        search(query, page, allowAdult)

    suspend fun discover(
        filter: MangaSearchFilter,
        query: String,
        page: Int,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT
    ): List<MangaCard> {
        val trimmed = query.trim()
        return when {
            trimmed.isNotEmpty() -> search(trimmed, page, allowAdult, preferredLanguage)
            filter.sort == MangaSort.LATEST -> latest(page, allowAdult, preferredLanguage)
            else -> popular(page, allowAdult, preferredLanguage)
        }
    }

    suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail

    suspend fun getDetail(card: MangaCard, allowAdult: Boolean, preferredLanguage: String): MangaDetail =
        getDetail(card, allowAdult)

    suspend fun getDetail(
        card: MangaCard,
        allowAdult: Boolean,
        preferredLanguage: String,
        fallbackIfEmpty: Boolean
    ): MangaDetail = getDetail(card, allowAdult, preferredLanguage)

    suspend fun getPages(chapter: MangaChapter): MangaChapterPages
}

internal object MangaHttp {
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    const val API_UA = "Zenflix/1.0 (Android)"
    val JSON_HEADERS = mapOf("Accept" to "application/json")

    suspend fun getText(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): String = AnimeHttp.getText(client, url, headers, userAgent)

    suspend fun getJson(
        client: OkHttpClient,
        json: Json,
        url: String,
        headers: Map<String, String> = JSON_HEADERS,
        userAgent: String = MOBILE_UA
    ): JsonElement = AnimeHttp.getJson(client, json, url, headers, userAgent)

    fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}

internal object MangaParse {
    private val isoRegex = Regex("""^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})""")
    private val numberRegex = Regex("""(\d+(?:\.\d+)?)""")

    fun html(raw: String?): String =
        if (raw.isNullOrBlank()) "" else Jsoup.parse(raw).text().trim()

    fun doc(html: String, baseUrl: String = ""): Document = Jsoup.parse(html, baseUrl)

    fun attrOrDataSrc(el: Element?): String? {
        if (el == null) return null
        return sequenceOf(
            el.attr("data-src"),
            el.attr("data-lazy-src"),
            el.attr("data-url"),
            el.attr("src")
        ).map { it.trim() }
            .firstOrNull { value ->
                value.isNotBlank() &&
                    !value.startsWith("data:") &&
                    !value.contains("blank.", ignoreCase = true) &&
                    !value.contains("placeholder", ignoreCase = true)
            }
    }

    fun absolute(base: String, raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return null
        return AnimeText.absoluteUrl(base, value)
    }

    fun number(raw: String?): Double? =
        numberRegex.find(raw.orEmpty())?.groupValues?.get(1)?.toDoubleOrNull()

    fun numberLabel(raw: String?): String =
        numberRegex.find(raw.orEmpty())?.groupValues?.get(1).orEmpty()

    fun cleanNumberLabel(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isBlank()) return ""
        val n = value.toDoubleOrNull()
        return if (n != null && n % 1.0 == 0.0) n.toLong().toString() else value
    }

    fun isoMillis(raw: String?): Long? {
        val match = isoRegex.find(raw?.trim().orEmpty()) ?: return null
        val values = match.groupValues
        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"))
        cal.isLenient = false
        return runCatching {
            cal.set(
                values[1].toInt(), values[2].toInt() - 1, values[3].toInt(),
                values[4].toInt(), values[5].toInt(), values[6].toInt()
            )
            cal.set(Calendar.MILLISECOND, 0)
            cal.timeInMillis
        }.getOrNull()
    }

    fun sortChapters(chapters: List<MangaChapter>): List<MangaChapter> =
        chapters.distinctBy { it.sourceId }.sortedWith(
            compareBy<MangaChapter>(
                { it.number ?: Double.MAX_VALUE },
                { it.publishedAt ?: Long.MAX_VALUE },
                { it.title }
            )
        )

    fun chapterTitle(numberLabel: String, extraTitle: String? = null): String {
        val base = if (numberLabel.isBlank()) "Chapter" else "Chapter $numberLabel"
        val extra = extraTitle?.trim().orEmpty()
        return if (extra.isBlank() || extra.equals(base, ignoreCase = true) || extra.equals(numberLabel, true)) {
            base
        } else {
            "$base · $extra"
        }
    }
}

internal fun JsonElement?.asObj(): JsonObject? = this as? JsonObject

internal fun JsonObject?.obj(key: String): JsonObject? = (this?.get(key)) as? JsonObject

internal fun JsonObject?.arr(key: String): JsonArray? = (this?.get(key)) as? JsonArray

internal fun JsonObject?.str(key: String): String? =
    ((this?.get(key)) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

internal fun JsonObject?.int(key: String): Int? = str(key)?.toDoubleOrNull()?.toInt()

internal fun JsonObject?.dbl(key: String): Double? = str(key)?.toDoubleOrNull()

internal fun JsonObject?.bool(key: String): Boolean? = str(key)?.toBooleanStrictOrNull()

internal fun JsonElement?.textValue(): String? =
    (this as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

internal fun interleaveManga(lists: List<List<MangaCard>>): List<MangaCard> {
    val out = ArrayList<MangaCard>()
    var index = 0
    while (true) {
        var added = false
        for (list in lists) {
            if (index < list.size) {
                out += list[index]
                added = true
            }
        }
        if (!added) break
        index++
    }
    return out.distinctBy { it.key }
}

internal suspend fun <T> onIo(block: suspend () -> T): T =
    withContext(Dispatchers.IO) { block() }
