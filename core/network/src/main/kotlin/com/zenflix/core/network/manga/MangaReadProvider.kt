package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.network.di.MangaOkHttp
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaReadProvider @Inject constructor(
    @MangaOkHttp private val client: OkHttpClient,
    private val json: Json
) : MangaSourceProvider {

    override val id: String = "mangaread"

    internal var baseUrl: String = "https://www.mangaread.org"

    private val browserHeaders: Map<String, String>
        get() = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer" to "$baseUrl/"
        )
    private val imageHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    private val mangaHref = Regex("""^(?:https?://[^/]+)?/manga/([^/?#]+)/?$""")
    private val chapterHref = Regex("""/manga/([^/?#]+)/(chapter[^/?#]*)/?(?:[?#].*)?$""")
    private val whitespace = Regex("""\s+""")

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(page = page, orderBy = "views")

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> =
        fetchList(page = page, orderBy = "latest")

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> = onIo {
        val url = "$baseUrl/?s=${MangaHttp.enc(query)}&post_type=wp-manga"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc, includeSearchLayout = true)
    }

    private suspend fun fetchList(page: Int, orderBy: String): List<MangaCard> = onIo {
        val path = if (page == 0) "/manga/" else "/manga/page/${page + 1}/"
        val url = "$baseUrl$path?m_orderby=$orderBy"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc)
    }

    private fun parseCards(doc: Document, includeSearchLayout: Boolean = false): List<MangaCard> {
        val out = LinkedHashMap<String, MangaCard>()
        val selectors = buildList {
            if (includeSearchLayout) add("div.c-tabs-item__content")
            add("div.page-item-detail")
            if (!includeSearchLayout) add("div.c-tabs-item__content")
        }
        val seenAnchors = HashSet<Element>()
        selectors.forEach { selector ->
            doc.select(selector).forEach { cardEl ->
                val link = cardEl.select("a[href]").firstOrNull { anchor ->
                    mangaHref.matches(anchor.attr("href").trim()) &&
                        !seenAnchors.contains(anchor) &&
                        anchor.selectFirst("img") != null
                } ?: cardEl.select("a[href]").firstOrNull { anchor ->
                    mangaHref.matches(anchor.attr("href").trim()) && !seenAnchors.contains(anchor)
                } ?: return@forEach
                seenAnchors += link
                val href = link.attr("href").trim()
                val slug = mangaHref.find(href)?.groupValues?.get(1) ?: return@forEach
                if (out.containsKey(slug)) return@forEach
                val title = cardEl.selectFirst(".post-title a, .post-title h3, h3 a")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: link.attr("title").trim().takeIf { it.isNotEmpty() }
                    ?: link.text().trim().takeIf { it.isNotEmpty() }
                    ?: slug
                val coverImg = cardEl.selectFirst(".summary_image img, .tab-thumb img, img")
                val cover = MangaParse.absolute(baseUrl, coverImg?.let { MangaParse.attrOrDataSrc(it) })
                val latest = cardEl.selectFirst(".latest-chap .chapter a, .chapter a")?.text()?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val format = when {
                    cardEl.text().contains("Manhwa", true) -> MangaFormat.MANHWA
                    cardEl.text().contains("Manhua", true) -> MangaFormat.MANHUA
                    cardEl.text().contains("Manga", true) -> MangaFormat.MANGA
                    else -> MangaFormat.UNKNOWN
                }
                out[slug] = MangaCard(
                    providerId = id,
                    sourceId = slug,
                    title = title,
                    coverUrl = cover,
                    coverHeaders = if (cover != null) imageHeaders else emptyMap(),
                    format = format,
                    latestChapter = latest
                )
            }
        }
        return out.values.toList()
    }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail = onIo {
        val url = "$baseUrl/manga/${card.sourceId}/"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)

        val title = doc.selectFirst(".post-title h1, .post-title, h1")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: card.title

        val cover = doc.selectFirst(".summary_image img")?.let { MangaParse.attrOrDataSrc(it) }
            ?.let { MangaParse.absolute(baseUrl, it) }
            ?: card.coverUrl

        val description = doc.selectFirst(".description-summary")?.text()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim().orEmpty()

        val meta = LinkedHashMap<String, String>()
        doc.select(".post-content_item").forEach { item ->
            val heading = item.selectFirst(".summary-heading")?.text()?.trim()?.trimEnd(':') ?: return@forEach
            val content = item.selectFirst(".summary-content")?.text()?.trim().orEmpty()
            if (heading.isNotEmpty() && content.isNotEmpty() && !meta.containsKey(heading)) {
                meta[heading] = content
            }
        }
        val author = meta["Author(s)"]?.takeIf { it.isNotEmpty() }
        val artist = meta["Artist(s)"]?.takeIf { it.isNotEmpty() && it != author }
        val genres = doc.select(".post-content_item .summary-content a[href*=/genres/], .wp-manga-tags-list a, .genres_content a")
            .map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val typeLabel = meta["Type"] ?: meta["Genre(s)"]
        val statusLabel = meta["Status"]
        val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(meta["Release"].orEmpty())?.value?.toIntOrNull()
        val format = MangaProviderCatalog.formatFromRaw(typeLabel.orEmpty().ifBlank { genres.joinToString(" ") })
            .let { if (it == MangaFormat.UNKNOWN) card.format else it }

        val chapters = doc.select(".wp-manga-chapter a[href*=/chapter], a[href*=/chapter-]")
            .mapNotNull { anchor ->
                val href = anchor.attr("href").trim()
                val match = chapterHref.find(href) ?: return@mapNotNull null
                val slug = match.groupValues[1]
                val chapterSlug = match.groupValues[2]
                val label = anchor.text().trim()
                val numberLabel = MangaParse.numberLabel(label.ifBlank { chapterSlug })
                val dateText = anchor.parent()?.selectFirst(".chapter-release-date")?.text()?.trim()
                MangaChapter(
                    providerId = id,
                    sourceId = "$slug/$chapterSlug",
                    title = label.ifBlank {
                        if (numberLabel.isNotBlank()) "Chapter $numberLabel" else chapterSlug.replace('-', ' ')
                    },
                    number = numberLabel.toDoubleOrNull(),
                    numberLabel = numberLabel,
                    publishedAt = parseDateMillis(dateText)
                )
            }
            .distinctBy { it.sourceId }
            .let { MangaParse.sortChapters(it) }

        val parsedCard = card.copy(
            title = title,
            coverUrl = cover,
            author = author ?: card.author,
            status = statusLabel ?: card.status,
            format = format,
            year = year ?: card.year,
            tags = genres.ifEmpty { card.tags }
        )
        MangaDetail(
            card = parsedCard,
            description = description,
            author = author,
            artist = artist,
            genres = genres,
            status = statusLabel,
            format = format,
            year = year,
            chapters = chapters
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val url = "$baseUrl/manga/${chapter.sourceId}/"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        val pages = doc.select(".reading-content img.wp-manga-chapter-img, .reading-content img")
            .mapNotNull { img ->
                val raw = sequenceOf(img.attr("data-src"), img.attr("src"))
                    .map { it.replace(whitespace, "").trim() }
                    .firstOrNull { it.isNotBlank() && !it.startsWith("data:") }
                    ?: return@mapNotNull null
                val pageUrl = MangaParse.absolute(baseUrl, raw) ?: return@mapNotNull null
                MangaPage(
                    url = pageUrl,
                    headers = imageHeaders,
                    width = img.attr("width").toIntOrNull(),
                    height = img.attr("height").toIntOrNull()
                )
            }
            .distinctBy { it.url }
        if (pages.isEmpty()) error("MangaRead returned no pages for this chapter")
        MangaChapterPages(chapter = chapter, pages = pages)
    }

    private fun parseDateMillis(raw: String?): Long? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return null
        val dmy = Regex("""^(\d{2})\.(\d{2})\.(\d{4})$""").find(value)
        if (dmy != null) {
            val cal = java.util.GregorianCalendar(java.util.TimeZone.getTimeZone("UTC"))
            cal.isLenient = false
            return runCatching {
                cal.set(
                    dmy.groupValues[3].toInt(),
                    dmy.groupValues[2].toInt() - 1,
                    dmy.groupValues[1].toInt(),
                    0, 0, 0
                )
                cal.set(java.util.Calendar.MILLISECOND, 0)
                cal.timeInMillis
            }.getOrNull()
        }
        return MangaParse.isoMillis(value)
    }
}
