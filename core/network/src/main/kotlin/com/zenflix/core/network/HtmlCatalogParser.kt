package com.zenflix.core.network

import com.zenflix.core.model.DirectFileEntry
import com.zenflix.core.model.FranchiseDetail
import com.zenflix.core.model.FranchiseSummary
import com.zenflix.core.model.HomeFeed
import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.ImageAsset
import com.zenflix.core.model.ReviewEntry
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TrailerClip
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

data class SiteConfig(
    val indexPath: String? = null,
    val namesPath: String? = null
)

data class TitlePageExtras(
    val trailers: List<TrailerClip> = emptyList(),
    val tags: List<String> = emptyList(),
    val reviews: List<ReviewEntry> = emptyList(),
    val franchiseName: String? = null,
    val franchiseSlug: String? = null,
    val similarIds: List<String> = emptyList(),
    val directorIds: List<Pair<String, String>> = emptyList()
)

object HtmlCatalogParser {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val audioTagRegex = Regex(
        """\b(HINDI|ENG|ENGLISH|ESP|SPANISH|LATINO|ITA|ITALIAN|RUS|RUSSIAN|UKR|UKRAINIAN|FRE|FRENCH|GER|GERMAN|JPN|JAPANESE|KOR|KOREAN|TAMIL|TELUGU|MALAYALAM|MULTI|DUAL[-.\s]?AUDIO|2AUDIO|DDP5\.1|DTS(?:-HD)?|ATMOS|TRUEHD)\b""",
        RegexOption.IGNORE_CASE
    )
    private val resRegex = Regex("""\b(2160p|4K|1080p|720p|480p)\b""", RegexOption.IGNORE_CASE)
    private val titleHrefRegex = Regex("""^/title/((?:tt|al)\d+)/?""")
    private val franchiseHrefRegex = Regex("""^/franchise/([^/]+)/?""")
    private val bgImgRegex = Regex("""/img/(p|b)/((?:tt|al)\d+\.[0-9a-f]+)-(\d+)\.""")
    private val bgTmRegex = Regex("""image\.tmdb\.org/t/p/w\d+(/[^\s"']+\.jpg)""")

    fun parseSiteConfig(html: String): SiteConfig {
        val doc = Jsoup.parse(html)
        val siteEl = doc.getElementById("site") ?: return SiteConfig()
        return runCatching {
            val obj = json.parseToJsonElement(siteEl.data()).jsonObject
            SiteConfig(
                indexPath = obj["index"]?.jsonPrimitive?.content,
                namesPath = obj["names"]?.jsonPrimitive?.content
            )
        }.getOrDefault(SiteConfig())
    }

    fun parseHomeFeed(html: String): Pair<HomeFeed, List<String>> {
        val doc = Jsoup.parse(html)
        val heroIds = linkedSetOf<String>()
        val railPairs = mutableListOf<Triple<String, String, List<String>>>()
        var spotlightId: String? = null

        doc.select("section.hero .hero__slide, .hero .hero__item, .hero__title a[href]").forEach { el ->
            val href = if (el.tagName() == "a") el.attr("href") else el.selectFirst("a[href]")?.attr("href").orEmpty()
            titleHrefRegex.find(href)?.groupValues?.getOrNull(1)?.let { heroIds.add(it) }
        }

        doc.select(".spot__title a[href]").firstOrNull()?.attr("href")?.let { href ->
            spotlightId = titleHrefRegex.find(href)?.groupValues?.getOrNull(1)
        }

        doc.select("section.rail").forEachIndexed { idx, railEl ->
            val h2 = railEl.selectFirst("h2.h2") ?: return@forEachIndexed
            val railId = h2.id().ifBlank { "rail-$idx" }
            if (railId == "r-continue" || railId == "r-foryou" || railId == "r-because") return@forEachIndexed
            val title = h2.text().trim()
            if (title.isBlank()) return@forEachIndexed

            val ids = railEl.select(".card[data-id]")
                .mapNotNull { it.attr("data-id").takeIf { id -> id.isNotBlank() } }
                .distinct()
            if (ids.isNotEmpty()) {
                railPairs.add(Triple(railId, title, ids))
            }
        }

        val genres = doc.select("a[href^=/genre/]").mapNotNull { a ->
            a.text().trim().takeIf { it.isNotBlank() }
        }.distinct()

        val allIds = (heroIds + railPairs.flatMap { it.third } + listOfNotNull(spotlightId)).distinct()
        val placeholderRails = railPairs.map { (id, title, ids) ->
            HomeRail(
                id = id,
                title = title,
                items = ids.map { TitleCard(id = it, title = it) },
                isRanked = id == "r-top10"
            )
        }

        val feed = HomeFeed(
            heroItems = heroIds.map { TitleCard(id = it, title = it) },
            rails = placeholderRails,
            spotlight = spotlightId?.let { TitleCard(id = it, title = it) },
            genres = genres
        )
        return feed to allIds
    }

    fun parseTitleExtras(html: String): TitlePageExtras {
        val doc = Jsoup.parse(html)

        val trailers = doc.select("[data-clip]").mapNotNull { el ->
            val clipId = el.attr("data-clip").trim()
            if (clipId.isBlank()) null
            else TrailerClip(
                youtubeId = clipId,
                title = el.attr("aria-label").ifBlank { el.attr("title").ifBlank { "Trailer" } }
            )
        }.distinctBy { it.youtubeId }

        val tags = doc.select("a[href*=?topic=]").mapNotNull {
            it.text().trim().takeIf { t -> t.isNotBlank() }
        }.distinct()

        val franchiseEl = doc.selectFirst("a[href^=/franchise/]")
        val franchiseSlug = franchiseEl?.attr("href")?.let {
            franchiseHrefRegex.find(it)?.groupValues?.getOrNull(1)
        }
        val franchiseName = franchiseEl?.text()?.trim()?.takeIf { it.isNotBlank() }

        val similarIds = doc.select("#r-similar").firstOrNull()?.closest("section.rail")
            ?.select(".card[data-id]")
            ?.mapNotNull { it.attr("data-id").takeIf { id -> id.isNotBlank() } }
            ?.distinct()
            ?: emptyList()

        val reviews = doc.select(".review, [data-review]").take(20).mapNotNull { el ->
            val text = el.selectFirst(".review__text, .review__body, p")?.text()?.trim().orEmpty()
            if (text.isBlank()) return@mapNotNull null
            ReviewEntry(
                author = el.selectFirst(".review__who, .review__author, b")?.text()?.trim().orEmpty(),
                score = el.selectFirst(".review__score, .score")?.text()?.trim().orEmpty(),
                text = text,
                date = el.selectFirst("time, .review__date")?.text()?.trim().orEmpty()
            )
        }

        val directorIds = doc.select("a[href^=/person/]").take(12).mapNotNull { el ->
            val pid = Regex("""/person/(\d+)/?""").find(el.attr("href"))?.groupValues?.getOrNull(1)
            val name = el.text().trim()
            if (pid != null && name.isNotBlank()) pid to name else null
        }.distinctBy { it.first }

        return TitlePageExtras(
            trailers = trailers,
            tags = tags,
            reviews = reviews,
            franchiseName = franchiseName,
            franchiseSlug = franchiseSlug,
            similarIds = similarIds,
            directorIds = directorIds
        )
    }

    fun parseFranchises(html: String): List<FranchiseSummary> {
        val doc = Jsoup.parse(html)
        return doc.select("a[href^=/franchise/]").mapNotNull { el ->
            val slug = franchiseHrefRegex.find(el.attr("href"))?.groupValues?.getOrNull(1) ?: return@mapNotNull null
            val name = el.selectFirst(".fran__name, .card__title, h2, h3, strong")?.text()?.trim()
                ?: el.text().trim()
            if (name.isBlank()) return@mapNotNull null
            val imgSrc = el.selectFirst("img")?.let { it.attr("src").ifBlank { it.attr("data-src") } }.orEmpty()
            val asset = parseImageHint(imgSrc)
            val countText = el.selectFirst(".fran__count, .meta, span")?.text().orEmpty()
            val count = Regex("""(\d+)""").find(countText)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            FranchiseSummary(
                slug = slug,
                name = name,
                titleCount = count,
                backdrop = asset
            )
        }.distinctBy { it.slug }
    }

    fun parseFranchiseDetail(slug: String, html: String): Pair<String, List<String>> {
        val doc = Jsoup.parse(html)
        val name = doc.selectFirst("h1")?.text()?.trim()?.ifBlank { slug } ?: slug
        val pageJson = doc.getElementById("page")?.data()
        val idsFromJson = if (!pageJson.isNullOrBlank()) {
            runCatching {
                val obj = json.parseToJsonElement(pageJson).jsonObject
                val regex = Regex("""\["((?:tt|al)\d+)"""")
                regex.findAll(obj.toString()).map { it.groupValues[1] }.toList()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val idsFromDom = doc.select(".card[data-id]").mapNotNull {
            it.attr("data-id").takeIf { id -> id.isNotBlank() }
        }
        return name to (idsFromJson + idsFromDom).distinct()
    }

    fun parsePersonIds(html: String): Pair<String, List<String>> {
        val doc = Jsoup.parse(html)
        val name = doc.selectFirst("h1")?.text()?.trim().orEmpty()
        val ids = doc.select(".card[data-id]").mapNotNull {
            it.attr("data-id").takeIf { id -> id.isNotBlank() }
        }.distinct()
        return name to ids
    }

    fun parseFilesDirectory(baseUrl: String, html: String): List<DirectFileEntry> {
        val doc = Jsoup.parse(html, baseUrl)
        return doc.select("a[href]").mapNotNull { link ->
            val href = link.attr("abs:href").ifBlank { link.attr("href") }
            val text = link.text().trim()
            if (text == "../" || text.isBlank()) return@mapNotNull null
            if (href.contains("discord.gg", ignoreCase = true)) return@mapNotNull null
            val isDir = href.endsWith("/")
            val isMedia = href.endsWith(".mkv", true) ||
                href.endsWith(".mp4", true) ||
                href.endsWith(".avi", true) ||
                href.endsWith(".webm", true)
            if (!isDir && !isMedia) return@mapNotNull null

            val rowText = link.closest("tr")?.text().orEmpty()
            val sizeLabel = Regex("""\b\d+(?:\.\d+)?\s*(?:GB|MB|GiB|MiB)\b""", RegexOption.IGNORE_CASE)
                .find(rowText)?.value.orEmpty()
            val res = resRegex.find(text)?.value?.uppercase().orEmpty()
            val audioTags = audioTagRegex.findAll(text)
                .map { it.value.uppercase() }
                .distinct()
                .toList()

            DirectFileEntry(
                name = text,
                url = href,
                sizeLabel = sizeLabel,
                resolution = res,
                audioTags = audioTags,
                isDirectory = isDir
            )
        }
    }

    private fun parseImageHint(src: String): ImageAsset? {
        if (src.isBlank()) return null
        bgImgRegex.find(src)?.let { m ->
            val kind = m.groupValues[1]
            val idHash = m.groupValues[2]
            return ImageAsset(b = "$kind/$idHash", w = listOf(480, 800, 1280), j = 800)
        }
        bgTmRegex.find(src)?.let { m ->
            return ImageAsset(x = "tm", u = m.groupValues[1], w = listOf(300, 780, 1280), j = 780)
        }
        return null
    }
}
