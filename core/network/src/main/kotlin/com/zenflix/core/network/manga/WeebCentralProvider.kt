package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDemographicFilter
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.network.di.MangaOkHttp
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WeebCentralProvider @Inject constructor(
    @MangaOkHttp private val client: OkHttpClient,
    private val json: Json
) : MangaSourceProvider {

    override val id: String = "weebcentral"

    internal var baseUrl: String = "https://weebcentral.com"

    private val browserHeaders: Map<String, String>
        get() = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer" to "$baseUrl/"
        )
    private val imageHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(text = "", sort = "Popularity", page = page, allowAdult = allowAdult)

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(text = "", sort = "Latest Updates", page = page, allowAdult = allowAdult)

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(text = query, sort = "Best Match", page = page, allowAdult = allowAdult)

    override suspend fun discover(
        filter: MangaSearchFilter,
        query: String,
        page: Int,
        allowAdult: Boolean,
        preferredLanguage: String
    ): List<MangaCard> {
        val trimmed = query.trim()
        val sort = when {
            trimmed.isNotEmpty() && filter.sort == MangaSort.POPULAR -> "Best Match"
            filter.sort == MangaSort.LATEST -> "Latest Updates"
            else -> "Popularity"
        }
        val extra = buildList {
            when (filter.format) {
                MangaFormatFilter.ALL -> Unit
                MangaFormatFilter.MANGA -> add("included_type" to "Manga")
                MangaFormatFilter.MANHWA -> add("included_type" to "Manhwa")
                MangaFormatFilter.MANHUA -> add("included_type" to "Manhua")
            }
            if (filter.status != MangaStatusFilter.ANY && filter.status.weebCentralValue.isNotBlank()) {
                add("included_status" to filter.status.weebCentralValue)
            }
            filter.genres.forEach { genre ->
                add("included_tag" to genre)
            }
            if (filter.demographic != MangaDemographicFilter.ANY) {
                add("included_tag" to filter.demographic.label)
            }
        }
        return fetchList(text = trimmed, sort = sort, page = page, allowAdult = allowAdult, extraParams = extra)
    }

    private suspend fun fetchList(
        text: String,
        sort: String,
        page: Int,
        allowAdult: Boolean,
        extraParams: List<Pair<String, String>> = emptyList()
    ): List<MangaCard> = onIo {
        val url = buildString {
            append(baseUrl)
            append("/search/data?author_name=&character_name=&text=")
            append(MangaHttp.enc(text))
            append("&limit=").append(PAGE_SIZE)
            append("&offset=").append(page * PAGE_SIZE)
            append("&sort=").append(MangaHttp.enc(sort))
            append("&order=Descending&official=Any")
            if (!allowAdult) append("&adult=False")
            extraParams.forEach { (k, v) ->
                append("&").append(k).append("=").append(MangaHttp.enc(v))
            }
            append("&display_mode=Full+Display")
        }
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc)
    }

    private fun parseCards(doc: Document): List<MangaCard> {
        val out = ArrayList<MangaCard>()
        val seriesRegex = Regex("/series/([A-Za-z0-9]+)")
        doc.select("article.bg-base-300").forEach { article ->
            val links = article.select("a[href*=/series/]")
            val href = links.map { it.attr("href") }.firstOrNull { seriesRegex.containsMatchIn(it) }
                ?: return@forEach
            val sourceId = seriesRegex.find(href)?.groupValues?.get(1) ?: return@forEach
            val title = links.map { it.text().trim() }
                .firstOrNull { it.isNotEmpty() && !it.equals("Subscribe", true) }
                ?: article.selectFirst("img[alt]")?.attr("alt")?.substringBefore(" cover")?.trim()
                ?: sourceId
            val coverEl = article.selectFirst("picture img[src], img[src], img[data-src]")
            val cover = MangaParse.absolute(baseUrl, coverEl?.let { MangaParse.attrOrDataSrc(it) })
            val cardText = article.text()
            val latest = Regex("""Chapter\s+[\d.]+""").find(cardText)?.value
            out += MangaCard(
                providerId = id,
                sourceId = sourceId,
                title = title,
                coverUrl = cover,
                coverHeaders = if (cover != null) imageHeaders else emptyMap(),
                latestChapter = latest
            )
        }
        return out.distinctBy { it.sourceId }
    }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail = onIo {
        val pageUrl = "$baseUrl/series/${card.sourceId}"
        val html = MangaHttp.getText(client, pageUrl, browserHeaders, MangaHttp.MOBILE_UA)
        val doc = MangaParse.doc(html, baseUrl)

        val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")
                ?.substringBefore(" | ")?.trim()?.takeIf { it.isNotEmpty() }
            ?: doc.title().substringBefore(" | ").trim().takeIf { it.isNotEmpty() }
            ?: card.title

        val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.startsWith("http") }
            ?: doc.selectFirst("img[src*=cover], img[data-src*=cover]")?.let { MangaParse.attrOrDataSrc(it) }
            ?: "https://temp.compsci88.com/cover/fallback/${card.sourceId}.jpg"

        val description = doc.select("strong")
            .firstOrNull { it.text().contains("Description", ignoreCase = true) }
            ?.parent()
            ?.selectFirst("p")
            ?.text()
            ?.trim()
            .orEmpty()

        val typeLabel = metaField(doc, "Type")
        val statusLabel = metaField(doc, "Status")
        val authorLabel = metaField(doc, "Author(s)")
        val releasedLabel = metaField(doc, "Released")
        val tagList = metaField(doc, "Tags(s)")
            ?.split(",")
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        val format = MangaProviderCatalog.formatFromRaw(typeLabel).let {
            if (it == MangaFormat.UNKNOWN) card.format else it
        }
        val year = Regex("""\b(1\d{3}|20\d{2})\b""").find(releasedLabel.orEmpty())?.groupValues?.get(1)?.toIntOrNull()

        val chaptersUrl = "$baseUrl/series/${card.sourceId}/full-chapter-list"
        val chaptersHtml = MangaHttp.getText(client, chaptersUrl, browserHeaders, MangaHttp.MOBILE_UA)
        val chapterDoc = MangaParse.doc(chaptersHtml, baseUrl)
        val chapterRegex = Regex("/chapters/([A-Za-z0-9]+)")
        val rawChapters = chapterDoc.select("a[href*=/chapters/]").mapNotNull { a ->
            val href = a.attr("href")
            val chapterId = chapterRegex.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
            val spans = a.select("span").map { it.text().trim() }.filter { it.isNotEmpty() }
            val label = (spans.firstOrNull { it.startsWith("Chapter", true) } ?: spans.firstOrNull() ?: a.text())
                .substringBefore("Last Read")
                .trim()
            val numberLabel = MangaParse.numberLabel(label)
            val title = if (label.startsWith("Chapter", true)) {
                label
            } else if (numberLabel.isNotBlank()) {
                "Chapter $numberLabel"
            } else {
                label.ifBlank { "Chapter" }
            }
            MangaChapter(
                providerId = id,
                sourceId = chapterId,
                title = title,
                number = numberLabel.toDoubleOrNull(),
                numberLabel = numberLabel,
                publishedAt = MangaParse.isoMillis(a.selectFirst("time[datetime]")?.attr("datetime"))
            )
        }
        val chapters = MangaParse.sortChapters(rawChapters)

        val parsedCard = card.copy(
            title = title,
            coverUrl = MangaParse.absolute(baseUrl, cover) ?: card.coverUrl,
            author = authorLabel ?: card.author,
            status = statusLabel ?: card.status,
            format = format,
            year = year ?: card.year,
            tags = tagList.ifEmpty { card.tags }
        )

        MangaDetail(
            card = parsedCard,
            description = description,
            author = authorLabel,
            genres = tagList,
            status = statusLabel,
            format = format,
            year = year,
            chapters = chapters
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val url = "$baseUrl/chapters/${chapter.sourceId}/images?reading_style=long_strip"
        val html = MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA)
        val doc = MangaParse.doc(html, baseUrl)
        val imgs = doc.select("#chapter-images img").ifEmpty { doc.select("img.max-w-full") }
        val pages = imgs.mapNotNull { img ->
            val src = img.attr("src").trim().ifBlank { img.attr("data-src").trim() }
            if (src.isBlank() || src.contains("broken_image", true)) return@mapNotNull null
            MangaPage(
                url = MangaParse.absolute(baseUrl, src) ?: src,
                headers = imageHeaders,
                width = img.attr("width").toIntOrNull(),
                height = img.attr("height").toIntOrNull()
            )
        }.distinctBy { it.url }
        if (pages.isEmpty()) error("Weeb Central returned no pages for this chapter")
        MangaChapterPages(chapter = chapter, pages = pages)
    }

    private fun metaField(doc: Document, label: String): String? {
        val strong = doc.select("strong").firstOrNull {
            it.text().trim().trimEnd(':').equals(label, ignoreCase = true)
        } ?: return null
        val parentText = strong.parent()?.text()?.trim().orEmpty()
        val idx = parentText.indexOf(':')
        if (idx < 0) return parentText.takeIf { it.isNotEmpty() }
        return parentText.substring(idx + 1).trim().takeIf { it.isNotEmpty() }
    }

    private companion object {
        const val PAGE_SIZE = 24
    }
}
