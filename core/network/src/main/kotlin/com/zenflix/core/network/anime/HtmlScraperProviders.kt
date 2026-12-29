package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.di.AnimeOkHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okio.ByteString.Companion.decodeBase64
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnimeHeavenProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "animeheaven"

    private data class EpEntry(val number: Int, val gateKey: String)
    private data class Catalog(val path: String, val episodes: List<EpEntry>)
    private val catalogCache = boundedLruMap<Int, Catalog>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val cat = getCatalog(context.metadata) ?: return emptyList()
        val entry = cat.episodes.firstOrNull { it.number == context.episode } ?: return emptyList()
        val gateHtml = AnimeHttp.getText(
            client,
            "$BASE/gate.php",
            mapOf("Referer" to "$BASE/${cat.path}", "Cookie" to "key=${entry.gateKey}")
        )
        val cleanHtml = HTML_COMMENT.replace(gateHtml, "")
        val urls = SOURCE_TAG.findAll(cleanHtml).mapNotNull { m ->
            AnimeText.attr(m.value, "src").trim()
                .takeIf { it.contains(".mp4", true) && it.contains("?${entry.gateKey}", true) }
        }.distinct().toList()

        val label = AnimeProviderCatalog.labelOf(id)
        return urls.mapIndexed { idx, url ->
            val hostPrefix = runCatching { URI(url).host.orEmpty().substringBefore('.') }.getOrDefault("")
            AnimeResolvedStream(
                providerId = id,
                providerLabel = label,
                url = url,
                kind = AnimeStreamKind.MP4,
                audio = AnimeAudio.SUB,
                qualityLabel = if (hostPrefix.isNotBlank()) "Mirror ${idx + 1} ($hostPrefix)" else "Mirror ${idx + 1}"
            )
        }
    }

    private suspend fun getCatalog(meta: AnimeMetadataInfo): Catalog? {
        catalogCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        val queries = titles.flatMap { listOf(AnimeText.baseSeriesTitle(it), it.substringBefore(':').trim(), it) }
            .filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(3)
        val candidates = queries.firstNotNullOfOrNull { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/search.php?s=${AnimeText.urlEncode(q)}", mapOf("Referer" to "$BASE/"))
                parseSearch(html)
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        } ?: return null

        val wantedSeason = AnimeText.seasonHint(titles)
        val ranked = candidates.distinctBy { it.first }
            .map { pair ->
                val score = titles.flatMap { listOf(it, AnimeText.baseSeriesTitle(it)) }
                    .maxOfOrNull { AnimeText.titleSelectionScore(it, pair.second) } ?: 0.0
                val seasonBonus = if (wantedSeason == null) 1 else if ((AnimeText.seasonNumber(pair.second) ?: 1) == wantedSeason) 2 else 0
                Triple(pair.first, seasonBonus, score)
            }
            .filter { it.third >= 0.28 }
            .sortedWith(compareByDescending<Triple<String, Int, Double>> { it.second }.thenByDescending { it.third })

        for ((path, _, _) in ranked.take(3)) {
            val html = runCatching { AnimeHttp.getText(client, "$BASE/$path", mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val eps = parseEpisodes(html)
            if (eps.isNotEmpty()) {
                val cat = Catalog(path, eps)
                catalogCache[meta.anilistId] = cat
                return cat
            }
        }
        return null
    }

    private fun parseSearch(html: String): List<Pair<String, String>> {
        val starts = CARD_START.findAll(html).map { it.range.last }.toList()
        return starts.mapIndexedNotNull { idx, start ->
            val block = html.substring(start, starts.getOrNull(idx + 1) ?: html.length)
            val path = ANIME_ANCHOR.find(block)?.groupValues?.get(1)?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            val title = NAME_ANCHOR.find(block)?.groupValues?.get(1)?.let(AnimeText::stripTags)?.takeIf { it.isNotBlank() }
                ?: IMG_TAG.find(block)?.value?.let { AnimeText.attr(it, "alt") }?.let(AnimeText::decodeEntities)?.takeIf { it.isNotBlank() }
                ?: return@mapIndexedNotNull null
            path to title.trim()
        }.distinctBy { it.first }
    }

    private fun parseEpisodes(html: String): List<EpEntry> {
        val anchors = GATE_ANCHOR.findAll(html).mapNotNull { m ->
            m.groupValues[1].takeIf { it.isNotBlank() }?.let { it to m.range.last }
        }.toList()
        return anchors.mapIndexedNotNull { idx, (key, start) ->
            val end = anchors.getOrNull(idx + 1)?.second ?: html.length
            val num = WATCH_NUMBER.find(html.substring(start, end))?.groupValues?.get(1)?.toFloatOrNull()?.toInt()
                ?: return@mapIndexedNotNull null
            EpEntry(num, key)
        }.distinctBy { it.number }.sortedBy { it.number }
    }

    private companion object {
        const val BASE = "https://animeheaven.me"
        val CARD_START = Regex("""<div\b[^>]*\bclass\s*=\s*['"][^'"]*\b(?:similarimg|chart)\b[^'"]*['"][^>]*>""", RegexOption.IGNORE_CASE)
        val ANIME_ANCHOR = Regex("""<a\b[^>]*\bhref\s*=\s*['"]?(?:/)?(anime\.php\?[^'"\s>]+)""", RegexOption.IGNORE_CASE)
        val NAME_ANCHOR = Regex("""<div\b[^>]*\bclass\s*=\s*['"][^'"]*\b(?:similarname|charttitle)\b[^'"]*['"][^>]*>\s*<a\b[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val IMG_TAG = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
        val GATE_ANCHOR = Regex("""gatea\(\s*(?:"|&quot;|')([0-9a-f]+)(?:"|&quot;|')\s*\)""", RegexOption.IGNORE_CASE)
        val WATCH_NUMBER = Regex("""<div\b[^>]*\bwatch2\b[^>]*>\s*(\d+(?:\.\d+)?)\s*</div>""", RegexOption.IGNORE_CASE)
        val SOURCE_TAG = Regex("""<source\b[^>]*>""", RegexOption.IGNORE_CASE)
        val HTML_COMMENT = Regex("""<!--[\s\S]*?-->""")
    }
}

@Singleton
class AniZoneProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "anizone"
    private val slugCache = boundedLruMap<Int, String>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val pageUrl = "$BASE/anime/$slug/${context.episode}"
        val html = AnimeHttp.getText(client, pageUrl, mapOf("Referer" to "$BASE/anime/$slug"))
        val hls = MEDIA_PLAYER.find(html)?.groupValues?.get(1)?.let(AnimeText::decodeEntities)
            ?: AnimeText.hlsUrls(html).firstOrNull()
            ?: return emptyList()
        val subs = TRACK_TAG.findAll(html).mapNotNull { m ->
            val tag = m.value
            if (!AnimeText.attr(tag, "kind").equals("subtitles", true)) return@mapNotNull null
            val u = AnimeText.attr(tag, "src").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val lbl = AnimeText.attr(tag, "label").ifBlank { "Subtitle" }
            val srclang = AnimeText.attr(tag, "srclang").ifBlank { AnimeText.normalizeLang(lbl) }
            SubtitleTrackDto(AnimeText.normalizeLang(srclang), lbl, src = AnimeText.absoluteUrl(BASE, u))
        }.toList()

        return listOf(
            AnimeResolvedStream(
                providerId = id,
                providerLabel = AnimeProviderCatalog.labelOf(id),
                url = hls,
                kind = AnimeStreamKind.HLS,
                audio = AnimeAudio.SUB,
                qualityLabel = "HD",
                headers = mapOf("Referer" to pageUrl),
                subtitles = subs
            )
        )
    }

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/anime?search=${AnimeText.urlEncode(q)}")
                ANIME_LINKS.findAll(html).map { link ->
                    val prefix = html.substring((link.range.first - 3_000).coerceAtLeast(0), link.range.first)
                    val title = FALLBACK_TITLE.findAll(prefix).lastOrNull()?.groupValues?.get(1)?.replace("\\'", "'")
                        ?: link.groupValues[1].replace('-', ' ')
                    link.groupValues[1] to title
                }.distinctBy { it.first }.toList()
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }
        val best = candidates.maxByOrNull { (_, t) ->
            titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
        } ?: return null
        val score = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, best.second) } ?: 0.0
        if (score < 0.28) return null
        slugCache[meta.anilistId] = best.first
        return best.first
    }

    private companion object {
        const val BASE = "https://anizone.to"
        val MEDIA_PLAYER = Regex("""<media-player[^>]+src=["']([^"']+\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE)
        val TRACK_TAG = Regex("""<track\b[^>]*>""", RegexOption.IGNORE_CASE)
        val ANIME_LINKS = Regex("""href=["'](?:https://anizone\.to)?/anime/([a-z0-9-]+)(?:[/?#][^"']*)?["']""", RegexOption.IGNORE_CASE)
        val FALLBACK_TITLE = Regex("""getTitle\(this\.anmTitles,\s*'((?:\\'|[^'])*)'\)""", RegexOption.IGNORE_CASE)
    }
}

@Singleton
class AnimeGgProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "animegg"
    private val slugCache = boundedLruMap<Int, String>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val seriesHtml = AnimeHttp.getText(client, "$BASE/series/$slug")
        val epSlug = LIST_ITEM.findAll(seriesHtml).firstNotNullOfOrNull { m ->
            val block = m.groupValues[1]
            if (!block.contains("anm_det_pop")) return@firstNotNullOfOrNull null
            val num = STRONG_NUMBER.find(block)?.groupValues?.get(1)?.toIntOrNull() ?: return@firstNotNullOfOrNull null
            if (num != context.episode) return@firstNotNullOfOrNull null
            val tag = DETAIL_ANCHOR.find(block)?.value ?: return@firstNotNullOfOrNull null
            AnimeText.attr(tag, "href").trimStart('/').substringBefore('#')
        } ?: return emptyList()

        val watchUrl = "$BASE/$epSlug"
        val watchHtml = AnimeHttp.getText(client, watchUrl, mapOf("Referer" to BASE))
        val tabs = TAB_ANCHOR.findAll(watchHtml).mapNotNull { m ->
            val tid = AnimeText.attr(m.value, "data-id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val version = AnimeText.attr(m.value, "data-version")
            val audio = if (version.startsWith("dub", true)) AnimeAudio.DUB else AnimeAudio.SUB
            val mirror = AnimeText.attr(m.value, "data-mirror").ifBlank { "AnimeGG" }
            Triple(tid, audio, mirror)
        }.toList()

        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()
        for ((tid, audio, mirror) in tabs.take(6)) {
            val embed = "$BASE/embed/$tid"
            val embedHtml = runCatching { AnimeHttp.getText(client, embed, mapOf("Referer" to BASE)) }.getOrDefault("")
            val hlsList = AnimeText.hlsUrls(embedHtml)
            hlsList.forEach { u ->
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = AnimeText.absoluteUrl(BASE, u), kind = AnimeStreamKind.HLS,
                    audio = audio, qualityLabel = mirror, headers = mapOf("Referer" to embed)
                )
            }
            MP4_FILE.findAll(embedHtml).forEach { m ->
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = AnimeText.absoluteUrl(BASE, m.groupValues[1]), kind = AnimeStreamKind.MP4,
                    audio = audio, qualityLabel = mirror, headers = mapOf("Referer" to embed)
                )
            }
            if (hlsList.isEmpty() && embedHtml.isNotBlank()) {
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = embed, kind = AnimeStreamKind.EMBED,
                    audio = audio, qualityLabel = "$mirror Embed", headers = mapOf("Referer" to embed)
                )
            }
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/search/?q=${AnimeText.urlEncode(q)}")
                MSE_ANCHOR.findAll(html).mapNotNull { m ->
                    val href = AnimeText.attr(m.groupValues[1], "href")
                    val id = SERIES_HREF.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
                    val strong = STRONG_TAG.find(m.groupValues[2])?.groupValues?.get(1)
                    id to (strong?.let(AnimeText::stripTags) ?: id.replace('-', ' '))
                }.toList()
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }
        val best = candidates.maxByOrNull { (_, t) ->
            titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
        } ?: return null
        val score = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, best.second) } ?: 0.0
        if (score < 0.28) return null
        slugCache[meta.anilistId] = best.first
        return best.first
    }

    private companion object {
        const val BASE = "https://www.animegg.org"
        val LIST_ITEM = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE)
        val STRONG_NUMBER = Regex("""<strong[^>]*>[\s\S]*?(\d+)\s*</strong>""", RegexOption.IGNORE_CASE)
        val DETAIL_ANCHOR = Regex("""<a\b[^>]*class=["'][^"']*anm_det_pop[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
        val TAB_ANCHOR = Regex("""<a\b[^>]*data-toggle=["']tab["'][^>]*>""", RegexOption.IGNORE_CASE)
        val MP4_FILE = Regex("""file:\s*["']([^"']+\.mp4[^"']*)["']""", RegexOption.IGNORE_CASE)
        val MSE_ANCHOR = Regex("""<a\b([^>]*class=["'][^"']*\bmse\b[^"']*["'][^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val SERIES_HREF = Regex("""^/series/([^/?#]+)""")
        val STRONG_TAG = Regex("""<strong[^>]*>([\s\S]*?)</strong>""", RegexOption.IGNORE_CASE)
    }
}

@Singleton
class AniNekoProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "anineko"
    private val slugCache = boundedLruMap<Int, String>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val watchUrl = "$BASE/watch/$slug/ep-${context.episode}"
        val html = AnimeHttp.getText(client, watchUrl, mapOf("Referer" to "$BASE/watch/$slug"))
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        SERVER_GRID.findAll(html).forEach { panel ->
            val audio = if (panel.groupValues[1].contains("dub", true)) AnimeAudio.DUB else AnimeAudio.SUB
            val embeds = DATA_VIDEO.findAll(panel.groupValues[2])
                .map { AnimeText.decodeEntities(it.groupValues[1]) }.distinct().take(3).toList()
            for (embed in embeds) {
                val embedHtml = runCatching { AnimeHttp.getText(client, embed, mapOf("Referer" to "$BASE/")) }.getOrDefault("")
                val subs = parseQuerySubs(embed)
                val hlsUrls = AnimeText.hlsUrls(embedHtml)
                hlsUrls.forEach { hls ->
                    out += AnimeResolvedStream(
                        providerId = id, providerLabel = label,
                        url = hls, kind = AnimeStreamKind.HLS,
                        audio = audio, qualityLabel = "HD",
                        headers = mapOf("Referer" to embed), subtitles = subs
                    )
                }
                if (hlsUrls.isEmpty()) {
                    out += AnimeResolvedStream(
                        providerId = id, providerLabel = label,
                        url = embed, kind = AnimeStreamKind.EMBED,
                        audio = audio, qualityLabel = "Embed",
                        headers = mapOf("Referer" to embed), subtitles = subs
                    )
                }
            }
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private fun parseQuerySubs(embedUrl: String): List<SubtitleTrackDto> {
        val query = embedUrl.substringAfter('?', "")
        if (query.isBlank()) return emptyList()
        val params = query.split('&').mapNotNull { part ->
            val i = part.indexOf('=')
            if (i <= 0) null else part.substring(0, i) to part.substring(i + 1)
        }
        val byName = params.toMap()
        return params.mapNotNull { (k, v) ->
            if (!v.startsWith("http")) return@mapNotNull null
            val lbl = when {
                k == "sub" -> "English"
                k.startsWith("caption") -> byName["sub${k.removePrefix("caption")}"] ?: "Subtitle"
                else -> return@mapNotNull null
            }
            SubtitleTrackDto(AnimeText.normalizeLang(lbl), lbl, src = v)
        }
    }

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/browser?keyword=${AnimeText.urlEncode(q)}")
                THUMB_ANCHOR.findAll(html).mapNotNull { m ->
                    val href = AnimeText.attr(m.groupValues[1], "href")
                    val sid = WATCH_HREF.find(href)?.groupValues?.get(1) ?: return@mapNotNull null
                    sid to AnimeText.stripTags(m.groupValues[2]).ifBlank { sid.replace('-', ' ') }
                }.toList()
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }
        val best = candidates.maxByOrNull { (_, t) ->
            titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
        } ?: return null
        val score = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, best.second) } ?: 0.0
        if (score < 0.28) return null
        slugCache[meta.anilistId] = best.first
        return best.first
    }

    private companion object {
        const val BASE = "https://anineko.to"
        val SERVER_GRID = Regex("""<div\b[^>]*class=["'][^"']*nv-server-grid[^"']*["'][^>]*data-id=["']([^"']+)["'][^>]*>([\s\S]*?)(?=<div\b[^>]*class=["'][^"']*nv-server-grid|$)""", RegexOption.IGNORE_CASE)
        val DATA_VIDEO = Regex("""data-video=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
        val THUMB_ANCHOR = Regex("""<a\b([^>]*class=["'][^"']*nv-anime-thumb[^"']*["'][^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val WATCH_HREF = Regex("""/watch/([^/?#]+)""")
    }
}

@Singleton
class AnimeKaiProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "animekai"

    private val matchCache = ConcurrentHashMap<Int, Pair<String, String>>()
    @Volatile private var mirrorCursor = 0

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val match = matchCache[context.metadata.anilistId] ?: resolveMatch(context.metadata)?.also {
            matchCache[context.metadata.anilistId] = it
        } ?: return emptyList()

        val (pageBase, html) = fetchEpisodePage(match.first, match.second, context.episode) ?: return emptyList()
        val servers = parseServers(html)
        if (servers.isEmpty()) return emptyList()

        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val wanted = if (audio == AnimeAudio.DUB) setOf("dub") else setOf("hsub", "sub", "softsub")
            val pool = servers.filter { it.first in wanted }
                .sortedByDescending { rankUrl(it.third) }
            val groupSubs = pool.flatMap { embedSubtitles(it.third) }.distinctBy { it.src }

            var foundDirect = false
            for ((_, srvName, videoUrl) in pool.take(4)) {
                val resolved = runCatching { resolveEmbed(label, pageBase, srvName, videoUrl, audio, groupSubs) }.getOrNull()
                if (resolved != null) {
                    out += resolved
                    foundDirect = true
                    break
                }
            }
            if (!foundDirect) {
                pool.take(2).forEach { (_, srvName, videoUrl) ->
                    out += AnimeResolvedStream(
                        providerId = id, providerLabel = label,
                        url = AnimeText.absoluteUrl(pageBase, videoUrl),
                        kind = AnimeStreamKind.EMBED,
                        audio = audio,
                        qualityLabel = srvName,
                        headers = mapOf("Referer" to "$pageBase/"),
                        subtitles = groupSubs
                    )
                }
            }
        }
        return out
    }

    private suspend fun resolveMatch(meta: AnimeMetadataInfo): Pair<String, String>? {
        val titles = meta.allTitles.take(3)
        for (offset in 0 until minOf(2, MIRRORS.size)) {
            val base = MIRRORS[(mirrorCursor + offset) % MIRRORS.size]
            val seen = mutableSetOf<String>()
            var best: Pair<String, Double>? = null
            var malProbes = 0
            for (title in titles) {
                val searchUrl = "$base/browser".toHttpUrl().newBuilder().addQueryParameter("keyword", title).build().toString()
                val html = runCatching { AnimeHttp.getText(client, searchUrl, mapOf("Referer" to "$base/")) }.getOrNull() ?: continue
                val cards = parseCards(html).filter { seen.add(it.first) }
                val ranked = cards.sortedByDescending { c -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, c.second) } ?: 0.0 }.take(5)
                for ((slug, cTitle) in ranked) {
                    val s = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, cTitle) } ?: 0.0
                    if (best == null || s > best.second) best = slug to s
                    if (meta.malId != null && malProbes < 3) {
                        malProbes++
                        val wHtml = runCatching { AnimeHttp.getText(client, "$base/watch/$slug", mapOf("Referer" to "$base/")) }.getOrNull()
                        val wMal = wHtml?.let {
                            (Regex("""myanimelist\.net/anime/(\d+)""").find(it)
                                ?: Regex("""data-mal(?:-id)?=["'](\d+)["']""").find(it))?.groupValues?.get(1)?.toIntOrNull()
                        }
                        if (wMal == meta.malId) {
                            mirrorCursor = MIRRORS.indexOf(base).coerceAtLeast(0)
                            return base to slug
                        }
                    }
                }
                if (meta.malId == null && (best?.second ?: 0.0) >= 0.35) break
            }
            best?.takeIf { it.second >= 0.35 }?.let {
                mirrorCursor = MIRRORS.indexOf(base).coerceAtLeast(0)
                return base to it.first
            }
        }
        mirrorCursor = (mirrorCursor + 2) % MIRRORS.size
        return null
    }

    private suspend fun fetchEpisodePage(preferredBase: String, slug: String, episode: Int): Pair<String, String>? {
        val bases = (listOf(preferredBase) + MIRRORS).distinct()
        for (base in bases.take(3)) {
            val html = runCatching {
                AnimeHttp.getText(client, "$base/watch/$slug/ep-$episode", mapOf("Referer" to "$base/watch/$slug"))
            }.getOrNull()
            if (!html.isNullOrBlank() && parseServers(html).isNotEmpty()) {
                return base to html
            }
        }
        return null
    }

    private suspend fun resolveEmbed(
        label: String,
        base: String,
        serverName: String,
        rawVideoUrl: String,
        audio: AnimeAudio,
        groupSubs: List<SubtitleTrackDto>
    ): AnimeResolvedStream? {
        var embed = AnimeText.absoluteUrl(base, rawVideoUrl)
        if (Regex("""anikai\.(?:to|cc)/iframe/""", RegexOption.IGNORE_CASE).containsMatchIn(embed)) {
            val wrapper = AnimeHttp.getText(client, embed, mapOf("Referer" to "$base/"))
            val nested = Regex("""<iframe\b[^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                .find(wrapper)?.groupValues?.get(1)
            if (!nested.isNullOrBlank()) embed = AnimeText.absoluteUrl(embed, nested)
        }
        val referer = "${AnimeText.originOf(embed)}/"
        val html = AnimeHttp.getText(client, embed, mapOf("Referer" to "$base/"))
        val hls = (Regex("""const\s+src\s*=\s*["']([^"']+\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?: Regex("""(?:["']file["']|file)\s*:\s*["']([^"']+\.m3u8[^"']*)["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1))
            ?.let { AnimeText.decodeEntities(it).replace("\\u0026", "&").replace("\\/", "/") }
            ?: AnimeText.hlsUrls(html).firstOrNull()
            ?: return null

        val hlsOrigin = AnimeText.originOf(hls)
        val check = runCatching {
            AnimeHttp.getText(client, hls, mapOf("Referer" to referer, "Origin" to hlsOrigin))
        }.getOrNull()
        if (check?.trimStart()?.startsWith("#EXTM3U") != true) return null

        val subs = (embedSubtitles(embed) + groupSubs).distinctBy { it.src }
        return AnimeResolvedStream(
            providerId = id, providerLabel = label,
            url = AnimeText.absoluteUrl(embed, hls),
            kind = AnimeStreamKind.HLS,
            audio = audio,
            qualityLabel = serverName,
            headers = mapOf("Referer" to referer, "Origin" to AnimeText.originOf(referer)),
            subtitles = subs
        )
    }

    private fun parseCards(html: String): List<Pair<String, String>> {
        val starts = Regex("""<div\b[^>]*class=["'][^"']*\baitem\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).findAll(html).toList()
        return starts.mapNotNull { m ->
            val end = starts.firstOrNull { it.range.first > m.range.first }?.range?.first ?: (m.range.first + 5000).coerceAtMost(html.length)
            val block = html.substring(m.range.first, end)
            val href = Regex("""href=["'](/watch/[^"']+)["']""", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1) ?: return@mapNotNull null
            val slug = Regex("""/watch/([a-z0-9][a-z0-9-]*)""", RegexOption.IGNORE_CASE).find(href)?.groupValues?.get(1) ?: return@mapNotNull null
            val titleTag = Regex("""<a\b[^>]*class=["'][^"']*\btitle\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(block)?.value.orEmpty()
            val title = AnimeText.attr(titleTag, "data-en").ifBlank { AnimeText.attr(titleTag, "title") }.ifBlank { slug.replace('-', ' ') }
            slug to title
        }.distinctBy { it.first }
    }

    private fun parseServers(html: String): List<Triple<String, String, String>> {
        val groups = Regex("""<[a-z0-9]+\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html).filter { t ->
            AnimeText.attr(t.value, "class").contains("server-items", true) && AnimeText.attr(t.value, "data-id").isNotBlank()
        }.toList()
        val out = mutableListOf<Triple<String, String, String>>()
        groups.forEachIndexed { idx, grp ->
            val lang = AnimeText.attr(grp.value, "data-id").lowercase()
            val end = groups.getOrNull(idx + 1)?.range?.first ?: html.length
            val block = html.substring(grp.range.last + 1, end)
            Regex("""<(?:span|div|li|a)\b[^>]*\bdata-video\s*=\s*(["']).*?\1[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .findAll(block).forEach { tag ->
                    val video = AnimeText.attr(tag.value, "data-video")
                    if (video.isNotBlank() && AnimeText.attr(tag.value, "class").contains("server", true)) {
                        val name = AnimeText.attr(tag.value, "data-name").ifBlank { AnimeText.attr(tag.value, "title") }.ifBlank { "Server" }
                        out += Triple(lang, name, video)
                    }
                }
        }
        return out
    }

    private fun embedSubtitles(embed: String): List<SubtitleTrackDto> {
        val raw = listOf("sub", "caption_1", "c1_file", "sub_file", "subtitle").firstNotNullOfOrNull { name ->
            Regex("""[?&]${Regex.escape(name)}=([^&]+)""", RegexOption.IGNORE_CASE).find(embed)?.groupValues?.get(1)
        } ?: return emptyList()
        val decoded = runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)
        if (!decoded.startsWith("http")) return emptyList()
        return listOf(SubtitleTrackDto("en", "English", src = decoded))
    }

    private fun rankUrl(url: String): Int = when {
        url.contains("vivibebe.", true) || url.contains("bibiemb.", true) || url.contains("vibeplayer.", true) -> 3
        url.contains("megaup", true) || url.contains("4spromax", true) -> 1
        else -> 2
    }

    private companion object {
        val MIRRORS = listOf("https://www3.anikai.cc", "https://www1.anikai.cc", "https://www2.anikai.cc", "https://www4.anikai.cc", "https://anikai.cc")
    }
}

@Singleton
class XfdmProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val aniListClient: AniListMetadataClient
) : AnimeSourceProvider {
    override val id: String = "xfdm"

    private val subjectPathCache = boundedLruMap<Int, String>(128)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val label = AnimeProviderCatalog.labelOf(id)
        val (bangumi, lili) = aniListClient.getKonohaXfdmData(context.metadata.anilistId)

        // Precomputed Konoha lili.json URL first
        lili?.urlFor(context.episode)?.let { precomputed ->
            return listOf(
                AnimeResolvedStream(
                    providerId = id,
                    providerLabel = label,
                    url = precomputed,
                    kind = if (precomputed.contains(".m3u8", true)) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                    audio = AnimeAudio.SUB,
                    qualityLabel = "Direct (Chinese Hardsub)"
                )
            )
        }

        val subjectId = bangumi?.id ?: return emptyList()
        val path = resolveSubjectPath(context.metadata.anilistId, subjectId, bangumi.search_names) ?: return emptyList()
        val subjectHtml = AnimeHttp.getText(client, "$BASE$path", mapOf("Referer" to "$BASE/"))
        val channels = WATCH_ANCHOR.findAll(subjectHtml).mapNotNull { m ->
            val wPath = m.groupValues[1]
            val num = EP_NUMBER.find(AnimeText.stripTags(m.groupValues[3]))?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            if (num == context.episode) wPath else null
        }.toList()

        val found = mutableListOf<AnimeResolvedStream>()
        for (wPath in channels.take(2)) {
            val watchHtml = runCatching { AnimeHttp.getText(client, "$BASE$wPath", mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val config = PLAYER_CONFIG.find(watchHtml)?.groupValues?.get(1) ?: continue
            val rawUrl = PLAYER_URL.find(config)?.groupValues?.get(1)?.replace("\\/", "/")?.replace("\\\\", "\\")?.trim()
                ?.takeIf { it.startsWith("http") } ?: continue
            found += AnimeResolvedStream(
                providerId = id,
                providerLabel = label,
                url = rawUrl,
                kind = if (rawUrl.contains(".m3u8", true)) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                audio = AnimeAudio.SUB,
                qualityLabel = runCatching { URI(rawUrl).host.orEmpty().substringBefore('.') }.getOrDefault("Mirror")
            )
            if (!rawUrl.contains("apn.moedot.net", true)) break
        }
        return found.sortedBy { it.url.contains("apn.moedot.net", true) }
    }

    private suspend fun resolveSubjectPath(anilistId: Int, bangumiId: Int, searchNames: List<String>): String? {
        subjectPathCache[anilistId]?.let { return it }
        val needle = bangumiId.toString()
        for (q in searchNames.filter { it.isNotBlank() }.take(3)) {
            val suggestUrl = "$BASE/index.php/ajax/suggest?mid=1&wd=${AnimeText.urlEncode(q)}&limit=50"
            val path = runCatching {
                val root = AnimeHttp.getJson(client, json, suggestUrl, mapOf("Referer" to "$BASE/")) as? JsonObject
                (root?.get("list") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.firstNotNullOfOrNull { row ->
                    val pic = row.str("pic").orEmpty()
                    if (COVER_ID.find(pic)?.groupValues?.get(1) != needle) return@firstNotNullOfOrNull null
                    row.intVal("id")?.let { "/bangumi/$it.html" }
                }
            }.getOrNull()
            if (path != null) {
                subjectPathCache[anilistId] = path
                return path
            }
        }
        return null
    }

    private companion object {
        const val BASE = "https://dm1.xfdm.pro"
        val COVER_ID = Regex("""/pic/cover/[^"'\s)]*?/(\d+)_[^"'\s)]*\.(?:jpg|jpeg|png|webp)""", RegexOption.IGNORE_CASE)
        val WATCH_ANCHOR = Regex("""<a\b[^>]*\bhref\s*=\s*['"](/watch/\d+/(\d+)/\d+\.html)['"][^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val EP_NUMBER = Regex("""第\s*0*(\d+)\s*[话話集]""")
        val PLAYER_CONFIG = Regex("""player_\w+\s*=\s*(\{[\s\S]*?\})\s*[;<]""", RegexOption.IGNORE_CASE)
        val PLAYER_URL = Regex("""["']url["']\s*:\s*"((?:[^"\\]|\\.)*)"""")
    }
}

@Singleton
class AnimeAv1Provider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val externalExtractor: AllAnimeExternalExtractor
) : AnimeSourceProvider {
    override val id: String = "animeav1"
    private val slugCache = ConcurrentHashMap<Int, String>()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val epData = fetchPageData("media/$slug/${context.episode}") ?: return emptyList()
        val embedsObj = epData["embeds"] as? JsonObject ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for ((cat, audio) in listOf("SUB" to AnimeAudio.SUB, "DUB" to AnimeAudio.DUB)) {
            val embeds = (embedsObj[cat] as? JsonArray).orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val srv = o.str("server") ?: return@mapNotNull null
                val u = o.str("url") ?: return@mapNotNull null
                srv to u
            }.sortedBy { rankServer(it.first) }

            for ((srv, url) in embeds) {
                val resolved = when (srv.lowercase()) {
                    "voe" -> resolveVoe(label, url, audio)
                    "yourupload" -> resolveYourUpload(label, url, audio)
                    "mp4upload" -> externalExtractor.resolve(url, srv, audio).map {
                        it.copy(providerId = id, providerLabel = label, language = "Spanish")
                    }
                    else -> emptyList()
                }
                if (resolved.isNotEmpty()) {
                    out += resolved
                    break
                }
            }
        }
        return out
    }

    private suspend fun resolveVoe(label: String, url: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        var html = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: return emptyList()
        var cfg = extractVoeConfig(html)
        if (cfg == null) {
            val redir = Regex("""window\.location\.href\s*=\s*['"](https://[^'"]+)['"]""").find(html)?.groupValues?.get(1)
            if (redir != null) {
                html = runCatching { AnimeHttp.getText(client, redir, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: return emptyList()
                cfg = extractVoeConfig(html)
            }
        }
        val source = cfg?.str("source")?.takeIf { it.startsWith("http") } ?: return emptyList()
        return listOf(
            AnimeResolvedStream(
                providerId = id, providerLabel = label, url = source,
                kind = AnimeStreamKind.HLS, audio = audio,
                qualityLabel = "VOE", language = "Spanish"
            )
        )
    }

    private suspend fun resolveYourUpload(label: String, url: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        val html = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: return emptyList()
        val video = Regex("""og:video["'][^>]*content=["']([^"']+)["']""").find(html)?.groupValues?.get(1)
            ?.takeIf { it.startsWith("http") && !it.endsWith("/novideo.mp4") } ?: return emptyList()
        val ref = "https://www.yourupload.com/"
        return listOf(
            AnimeResolvedStream(
                providerId = id, providerLabel = label, url = video,
                kind = AnimeStreamKind.MP4, audio = audio,
                qualityLabel = "YourUpload", language = "Spanish",
                headers = mapOf("Referer" to ref)
            )
        )
    }

    private fun extractVoeConfig(html: String): JsonObject? = runCatching {
        val marker = "<script type=\"application/json\">"
        val s = html.indexOf(marker).takeIf { it >= 0 }?.plus(marker.length) ?: return null
        val e = html.indexOf("</script>", s).takeIf { it > s } ?: return null
        val enc = (json.parseToJsonElement(html.substring(s, e)) as? JsonArray)?.firstOrNull()?.let { (it as? JsonPrimitive)?.contentOrNull } ?: return null
        var text = buildString(enc.length) {
            enc.forEach { c ->
                append(when (c) {
                    in 'a'..'z' -> 'a' + (c - 'a' + 13) % 26
                    in 'A'..'Z' -> 'A' + (c - 'A' + 13) % 26
                    else -> c
                })
            }
        }
        listOf("@$", "^^", "~@", "%?", "*~", "!!", "#&").forEach { text = text.replace(it, "") }
        fun pad(v: String) = v + "=".repeat((4 - v.length % 4) % 4)
        val firstBytes = pad(text).decodeBase64()?.toByteArray() ?: return null
        val shifted = String(firstBytes, Charsets.ISO_8859_1)
            .map { (it.code - 3).toChar() }.joinToString("").reversed()
        val secondBytes = pad(shifted).decodeBase64()?.toByteArray() ?: return null
        val decoded = String(secondBytes, Charsets.UTF_8)
        json.parseToJsonElement(decoded) as? JsonObject
    }.getOrNull()

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val hits = titles.flatMap { q ->
            runCatching {
                val data = fetchPageData("catalogo", "search" to q) ?: return@runCatching emptyList()
                (data["results"] as? JsonArray).orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val s = o.str("slug") ?: return@mapNotNull null
                    s to o.str("title").orEmpty()
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }.take(3)

        val matched = hits.firstOrNull { (slug, hTitle) ->
            if (meta.malId == null && titles.none { AnimeText.foldTitle(it) == AnimeText.foldTitle(hTitle) }) {
                return@firstOrNull false
            }
            val detail = fetchPageData("media/$slug")?.get("media") as? JsonObject ?: return@firstOrNull false
            meta.malId == null || detail.intVal("malId") == meta.malId
        }?.first ?: return null

        slugCache[meta.anilistId] = matched
        return matched
    }

    private suspend fun fetchPageData(path: String, vararg query: Pair<String, String>): JsonObject? {
        val url = "$BASE/$path/__data.json".toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build().toString()
        val text = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val nodes = root["nodes"] as? JsonArray ?: return null
        val flat = nodes.lastOrNull { (it as? JsonObject)?.str("type") == "data" }
            ?.let { (it as JsonObject)["data"] as? JsonArray } ?: return null
        return hydrate(flat, 0, 0) as? JsonObject
    }

    private fun hydrate(flat: JsonArray, idx: Int, depth: Int): JsonElement {
        if (idx < 0 || idx >= flat.size || depth > 64) return JsonNull
        return when (val v = flat[idx]) {
            is JsonObject -> JsonObject(v.mapValues { (_, ref) -> resolveRef(flat, ref, depth) })
            is JsonArray -> if ((v.firstOrNull() as? JsonPrimitive)?.isString == true) v else JsonArray(v.map { resolveRef(flat, it, depth) })
            else -> v
        }
    }

    private fun resolveRef(flat: JsonArray, ref: JsonElement, depth: Int): JsonElement {
        val idx = (ref as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: return JsonNull
        return hydrate(flat, idx, depth + 1)
    }

    private fun rankServer(srv: String): Int = when (srv.lowercase()) {
        "voe" -> 0
        "yourupload" -> 1
        "mp4upload" -> 2
        else -> 99
    }

    private companion object {
        const val BASE = "https://animeav1.com"
    }
}
