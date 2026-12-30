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
class MangaPillProvider @Inject constructor(
    @MangaOkHttp private val client: OkHttpClient,
    private val json: Json
) : MangaSourceProvider {

    override val id: String = "mangapill"

    internal var baseUrl: String = "https://mangapill.com"

    private val browserHeaders: Map<String, String>
        get() = mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Referer" to "$baseUrl/"
        )
    private val imageHeaders: Map<String, String>
        get() = mapOf("Referer" to "$baseUrl/")

    private val cardHref = Regex("""/manga/(\d+)/([^/?#]+)""")
    private val chapterHref = Regex("""^/chapters/([^/?#]+/[^/?#]+)""")
    private val chapterNumber = Regex("""(?i)chapter\s*([\d.]+)""")

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> = onIo {
        val url = "$baseUrl/"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc)
    }

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> = onIo {
        val url = "$baseUrl/mangas/new?page=${page + 1}"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc)
    }

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> = onIo {
        val url = "$baseUrl/search?q=${MangaHttp.enc(query)}"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        parseCards(doc)
    }

    private fun parseCards(doc: Document): List<MangaCard> {
        val out = LinkedHashMap<String, MangaCard>()
        doc.select("a[href]").forEach { anchor ->
            val match = cardHref.find(anchor.attr("href")) ?: return@forEach
            val sourceId = "${match.groupValues[1]}/${match.groupValues[2]}"
            val existing = out[sourceId]
            val container = cardContainer(anchor)
            val title = titleOf(anchor, container) ?: existing?.title ?: return@forEach
            val coverImg = anchor.selectFirst("img") ?: container?.selectFirst("img")
            val cover = MangaParse.absolute(baseUrl, coverImg?.let { MangaParse.attrOrDataSrc(it) })
                ?: existing?.coverUrl
            val cardText = container?.text().orEmpty()
            val format = when {
                cardText.contains("manhwa", true) -> MangaFormat.MANHWA
                cardText.contains("manhua", true) -> MangaFormat.MANHUA
                cardText.contains("manga", true) -> MangaFormat.MANGA
                else -> existing?.format ?: MangaFormat.UNKNOWN
            }
            val year = Regex("""\b(19\d{2}|20\d{2})\b""").find(cardText)?.value?.toIntOrNull()
            out[sourceId] = MangaCard(
                providerId = id,
                sourceId = sourceId,
                title = title,
                coverUrl = cover,
                coverHeaders = if (cover != null) imageHeaders else emptyMap(),
                status = existing?.status,
                format = format,
                latestChapter = existing?.latestChapter,
                year = year ?: existing?.year,
                tags = existing?.tags.orEmpty()
            )
        }
        return out.values.toList()
    }

    private fun cardContainer(anchor: Element): Element? {
        var current: Element? = anchor
        var withImage: Element? = null
        repeat(4) {
            val el = current ?: return withImage
            if (el.selectFirst("img") != null) {
                if (withImage == null) withImage = el
                if (titleOf(anchor, el, allowFallback = false) != null) return el
            }
            current = el.parent()
        }
        return withImage
    }

    private fun titleOf(
        anchor: Element,
        container: Element?,
        allowFallback: Boolean = true
    ): String? {
        sequenceOf(anchor, container)
            .filterNotNull()
            .flatMap { it.select(".font-black, .font-bold").asSequence() }
            .map { it.text().trim() }
            .firstOrNull { text ->
                text.length > 1 &&
                    !text.startsWith("#") &&
                    text.lowercase() !in setOf("manga", "manhwa", "manhua")
            }
            ?.let { return it }
        val ownText = anchor.text().trim()
        if (ownText.length > 1 && !ownText.startsWith("#")) return ownText
        if (allowFallback) {
            anchor.selectFirst("img[alt]")?.attr("alt")?.trim()?.let { alt ->
                if (alt.length > 1 && !alt.equals("cover", true)) return alt
            }
        }
        return null
    }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail = onIo {
        val url = "$baseUrl/manga/${card.sourceId}"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)

        val title = doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() } ?: card.title
        val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
            ?.takeIf { it.startsWith("http") }
            ?: card.coverUrl
        val description = doc.selectFirst("p.text--secondary")?.text()?.trim().orEmpty()
        val typeLabel = metaValue(doc, "Type")
        val statusLabel = metaValue(doc, "Status")
        val yearLabel = metaValue(doc, "Year")
        val genres = doc.select("a[href^=/search?genre=]").map { it.text().trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        val format = MangaProviderCatalog.formatFromRaw(typeLabel).let {
            if (it == MangaFormat.UNKNOWN) card.format else it
        }
        val chapters = doc.select("a[href^=/chapters/]").mapNotNull { anchor ->
            val href = anchor.attr("href")
            val chapterId = chapterHref.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
            val label = anchor.text().trim().ifBlank { anchor.attr("title").trim() }
            val numberLabel = MangaParse.numberLabel(label.ifBlank { href })
            MangaChapter(
                providerId = id,
                sourceId = chapterId,
                title = when {
                    label.startsWith("Chapter", true) -> label
                    numberLabel.isNotBlank() -> "Chapter $numberLabel"
                    label.isNotBlank() -> label
                    else -> "Chapter"
                },
                number = numberLabel.toDoubleOrNull(),
                numberLabel = numberLabel
            )
        }.let { MangaParse.sortChapters(it) }

        val parsedCard = card.copy(
            title = title,
            coverUrl = cover,
            author = card.author,
            status = statusLabel ?: card.status,
            format = format,
            year = yearLabel?.toIntOrNull() ?: card.year,
            tags = genres.ifEmpty { card.tags }
        )
        MangaDetail(
            card = parsedCard,
            description = description,
            status = statusLabel,
            format = format,
            year = yearLabel?.toIntOrNull(),
            genres = genres,
            chapters = chapters
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val url = "$baseUrl/chapters/${chapter.sourceId}"
        val doc = MangaParse.doc(MangaHttp.getText(client, url, browserHeaders, MangaHttp.MOBILE_UA), baseUrl)
        val pages = doc.select("img.js-page").ifEmpty { doc.select("picture img[data-src], img.js-page") }
            .mapNotNull { img ->
                val raw = MangaParse.attrOrDataSrc(img) ?: return@mapNotNull null
                val pageUrl = MangaParse.absolute(baseUrl, raw) ?: return@mapNotNull null
                MangaPage(
                    url = pageUrl,
                    headers = imageHeaders,
                    width = img.attr("width").toIntOrNull(),
                    height = img.attr("height").toIntOrNull()
                )
            }
            .distinctBy { it.url }
        if (pages.isEmpty()) {
            // Some pages lazy-load via data-src on `.js-page` without width/height.
            val fallback = doc.select("img[data-src]").mapNotNull { img ->
                val raw = MangaParse.attrOrDataSrc(img) ?: return@mapNotNull null
                val pageUrl = MangaParse.absolute(baseUrl, raw) ?: return@mapNotNull null
                MangaPage(url = pageUrl, headers = imageHeaders)
            }.distinctBy { it.url }
            if (fallback.isNotEmpty()) {
                return@onIo MangaChapterPages(chapter = chapter, pages = fallback)
            }
            error("MangaPill returned no pages for this chapter")
        }
        MangaChapterPages(chapter = chapter, pages = pages)
    }

    private fun metaValue(doc: Document, label: String): String? {
        val labelEl = doc.select("label.text-secondary")
            .firstOrNull { it.text().trim().equals(label, ignoreCase = true) }
            ?: return null
        return labelEl.nextElementSibling()?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: labelEl.parent()?.selectFirst("div")?.text()?.trim()?.takeIf { it.isNotEmpty() }
    }
}
