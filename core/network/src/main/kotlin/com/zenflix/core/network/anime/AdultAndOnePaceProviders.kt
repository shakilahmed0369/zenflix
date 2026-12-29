package com.zenflix.core.network.anime

import android.media.MediaCodecList
import android.os.Build
import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.EpisodeItem
import com.zenflix.core.model.ImageAsset
import com.zenflix.core.model.SeasonItem
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleDataJson
import com.zenflix.core.model.TitleDetailBundle
import com.zenflix.core.network.di.AnimeOkHttp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HentaiHavenProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "hentaihaven"

    @Volatile private var cachedSlugs: Pair<List<String>, Long>? = null
    private val slugCache = ConcurrentHashMap<Int, String>()
    private val catMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val epUrl = "$BASE/watch/$slug/episode-${context.episode}/"
        val html = AnimeHttp.getText(client, epUrl, mapOf("Referer" to "$BASE/"), AnimeHttp.DESKTOP_UA)
        val m3u8 = Regex("""https://[A-Za-z0-9.-]+/[A-Za-z0-9/_.-]+\.m3u8""").find(html)?.value ?: return emptyList()
        return listOf(
            AnimeResolvedStream(
                providerId = id,
                providerLabel = AnimeProviderCatalog.labelOf(id),
                url = m3u8,
                kind = AnimeStreamKind.HLS,
                audio = AnimeAudio.SUB,
                qualityLabel = "HLS",
                headers = mapOf("Referer" to "$BASE/")
            )
        )
    }

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        if (titles.isEmpty()) return null
        val slugs = getCatalogue()
        val found = slugs.mapNotNull { slug ->
            val asTitle = slug.replace('-', ' ')
            val score = titles.maxOf { AnimeText.diceWordsScore(it, asTitle) }
            if (score >= 0.85) slug to score else null
        }.maxByOrNull { it.second }?.first
        if (found != null) slugCache[meta.anilistId] = found
        return found
    }

    private suspend fun getCatalogue(): List<String> {
        val now = System.currentTimeMillis()
        cachedSlugs?.takeIf { now - it.second < 24 * 3600_000L }?.let { return it.first }
        return catMutex.withLock {
            cachedSlugs?.takeIf { System.currentTimeMillis() - it.second < 24 * 3600_000L }?.let { return@withLock it.first }
            val all = listOf("en-manga-sitemap-1.xml", "en-manga-sitemap-2.xml").flatMap { map ->
                runCatching {
                    val xml = AnimeHttp.getText(client, "$BASE/$map", mapOf("Referer" to "$BASE/"), AnimeHttp.DESKTOP_UA)
                    Regex("""https://hentaihaven\.xxx/watch/([a-z0-9-]+)/?<""").findAll(xml)
                        .map { it.groupValues[1] }.toList()
                }.getOrDefault(emptyList())
            }.distinct()
            if (all.isNotEmpty()) cachedSlugs = all to System.currentTimeMillis()
            all
        }
    }

    private companion object {
        const val BASE = "https://hentaihaven.xxx"
    }
}

@Singleton
class HStreamProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "hstream"

    @Volatile private var cachedSeries: Pair<Set<String>, Long>? = null
    private val slugCache = ConcurrentHashMap<Int, String>()
    private val catMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val slug = resolveSlug(context.metadata) ?: return emptyList()
        val pageUrl = "$BASE/hentai/$slug-${context.episode}"
        val res = AnimeHttp.getRaw(client, pageUrl, mapOf("Accept" to "text/html,*/*"), AnimeHttp.DESKTOP_UA)
        if (!res.isSuccessful) return emptyList()
        val html = res.text
        val cookies = res.headers.values("Set-Cookie")
            .map { it.substringBefore(';').trim() }.filter { it.contains('=') }.joinToString("; ")
        val epId = Regex("""<input[^>]*\bid="e_id"[^>]*\bvalue="(\d+)"""").find(html)?.groupValues?.get(1) ?: return emptyList()
        val csrf = (Regex("""data-csrf="([^"]+)"""").find(html) ?: Regex("""<meta name="csrf-token" content="([^"]+)"""").find(html))
            ?.groupValues?.get(1) ?: return emptyList()
        if (cookies.isBlank()) return emptyList()

        val apiRes = AnimeHttp.postJson(
            client, json, "$BASE/player/api", """{"episode_id":"$epId"}""",
            mapOf("Cookie" to cookies, "X-CSRF-TOKEN" to csrf, "X-Requested-With" to "XMLHttpRequest", "Referer" to pageUrl, "Origin" to BASE),
            AnimeHttp.DESKTOP_UA
        ) as? JsonObject ?: return emptyList()

        val streamPath = apiRes.str("stream_url")?.trim('/') ?: return emptyList()
        val mirrors = (apiRes["stream_domains"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trimEnd('/') }
            .filter { it.startsWith("https://") }
        if (mirrors.isEmpty()) return emptyList()

        val leadMirror = mirrors.first()
        val extras = (apiRes["extra_subtitles"] as? JsonObject).orEmpty()
            .mapNotNull { (code, name) ->
                (name as? JsonPrimitive)?.contentOrNull?.let { code to it }
            }
        val subs = listOf(SubtitleTrackDto("en", "English", src = "$leadMirror/$streamPath/eng.vtt")) +
            extras.sortedBy { it.second }.map { (code, name) ->
                SubtitleTrackDto(code, "$name (auto)", src = "$leadMirror/$streamPath/autotrans/$code.ass", mimeType = "text/x-ssa")
            }

        val label = AnimeProviderCatalog.labelOf(id)
        val renditions = buildList {
            if (supportsHardwareAv1()) add(Triple("1080/manifest.mpd", AnimeStreamKind.DASH, "1080p AV1"))
            add(Triple("720/manifest.mpd", AnimeStreamKind.DASH, "720p DASH"))
            add(Triple("x264.720p.mp4", AnimeStreamKind.MP4, "720p MP4"))
        }
        return renditions.mapIndexed { i, (file, kind, q) ->
            val m = mirrors[i % mirrors.size]
            AnimeResolvedStream(
                providerId = id, providerLabel = label,
                url = "$m/$streamPath/$file", kind = kind,
                audio = AnimeAudio.SUB, qualityLabel = q,
                headers = mapOf("Referer" to "$BASE/"),
                subtitles = subs
            )
        }
    }

    private suspend fun resolveSlug(meta: AnimeMetadataInfo): String? {
        slugCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        if (titles.isEmpty()) return null
        val series = getSeriesSet()
        val found = series.mapNotNull { slug ->
            val base = slug.replace('-', ' ').replace(Regex("""\s+s(\d+)$"""), " $1")
            val score = titles.maxOf { t ->
                val tBase = t.substringBefore(':').trim()
                maxOf(AnimeText.diceWordsScore(t, base), AnimeText.diceWordsScore(tBase, base))
            }
            if (score >= 0.85) slug to score else null
        }.maxByOrNull { it.second }?.first
        if (found != null) slugCache[meta.anilistId] = found
        return found
    }

    private suspend fun getSeriesSet(): Set<String> {
        val now = System.currentTimeMillis()
        cachedSeries?.takeIf { now - it.second < 6 * 3600_000L }?.let { return it.first }
        return catMutex.withLock {
            cachedSeries?.takeIf { System.currentTimeMillis() - it.second < 6 * 3600_000L }?.let { return@withLock it.first }
            val xml = runCatching { AnimeHttp.getText(client, "$BASE/sitemap.xml", userAgent = AnimeHttp.DESKTOP_UA) }.getOrDefault("")
            val entries = Regex("""<loc>https://hstream\.moe/hentai/([a-z0-9-]+)/?</loc>""").findAll(xml)
                .map { it.groupValues[1] }.toHashSet()
            val series = entries.mapNotNull { e ->
                val m = Regex("""(.+)-(\d+)""").matchEntire(e) ?: return@mapNotNull null
                m.groupValues[1].takeIf { it in entries }
            }.toSet()
            if (series.isNotEmpty()) cachedSeries = series to System.currentTimeMillis()
            series
        }
    }

    private fun supportsHardwareAv1(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && info.isHardwareAccelerated && info.supportedTypes.any { it.equals("video/av01", true) }
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val BASE = "https://hstream.moe"
    }
}

@Singleton
class OnePaceProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "onepace"

    data class FileEntry(val fileId: String?, val href: String?, val resolution: Int?)
    data class FileGroup(val sub: String?, val dub: String?, val closedCaptions: Boolean, val variant: String?, val files: List<FileEntry>)
    data class PaceEpisode(
        val number: Int,
        val title: String,
        val description: String,
        val durationMin: Int,
        val still: String?,
        val groups: List<FileGroup>
    )

    @Volatile private var cachedCatalogue: Pair<List<PaceEpisode>, Long>? = null
    private val catMutex = Mutex()
    private val noRedirectClient by lazy {
        client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    }

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val cat = getCatalogue()
        val ep = cat.getOrNull(context.episode - 1) ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val group = ep.groups.filter { g ->
                when (audio) {
                    AnimeAudio.SUB -> g.dub == null || g.dub == "ja"
                    AnimeAudio.DUB -> g.dub == "en"
                }
            }.sortedWith(compareBy({ it.closedCaptions }, { it.variant != null })).firstOrNull() ?: continue

            val sortedFiles = group.files.sortedByDescending { it.resolution ?: 0 }.take(3)
            for (f in sortedFiles) {
                val streamUrl = resolveFileEntryUrl(f) ?: continue
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = streamUrl,
                    kind = AnimeStreamKind.MP4, audio = audio,
                    qualityLabel = f.resolution?.let { "${it}p" } ?: "MP4"
                )
            }
        }
        return out
    }

    private suspend fun resolveFileEntryUrl(entry: FileEntry): String? {
        entry.fileId?.let { return "https://pixeldrain.net/api/file/$it" }
        val href = entry.href ?: return null
        val targetUrl = AnimeText.absoluteUrl(WATCH_URL, href)
        val location = runCatching {
            val res = AnimeHttp.getRaw(noRedirectClient, targetUrl)
            res.headers["Location"]
        }.getOrNull() ?: return null
        val pixelId = Regex("""pixeldrain\.net/(?:u|api/file)/([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
            .find(location)?.groupValues?.get(1)
        return pixelId?.let { "https://pixeldrain.net/api/file/$it" } ?: location
    }

    suspend fun buildTitleCard(): TitleCard {
        val count = runCatching { getCatalogue().size }.getOrDefault(0)
        return TitleCard(
            id = SYNTHETIC_ID,
            title = "One Pace",
            isSeriesFlag = 1,
            year = 2013,
            seasonCount = 1,
            episodeCount = count,
            anime = 1,
            poster = ImageAsset(u = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21-ELSYx3yMPcKM.jpg"),
            backdrop = ImageAsset(u = "https://s4.anilist.co/file/anilistcdn/media/anime/banner/21-wf37VakJmZqs.jpg"),
            genres = listOf("Action", "Adventure", "Comedy", "Drama", "Fantasy")
        )
    }

    suspend fun buildTitleDetailBundle(): TitleDetailBundle {
        val eps = getCatalogue()
        val card = buildTitleCard()
        val epItems = eps.map { ep ->
            EpisodeItem(
                number = ep.number,
                id = "$SYNTHETIC_ID:1:${ep.number}",
                title = ep.title,
                overview = ep.description,
                still = ep.still?.let { ImageAsset(u = it) }
            )
        }
        val data = TitleDataJson(
            id = SYNTHETIC_ID,
            row = card,
            story = "One Pace is a fan project that recuts the One Piece anime to match the pacing of Eiichiro Oda's manga by removing filler and padding.",
            seasons = listOf(SeasonItem(number = 1, eps = epItems))
        )
        return TitleDetailBundle(data = data)
    }

    suspend fun getCatalogue(): List<PaceEpisode> {
        val now = System.currentTimeMillis()
        cachedCatalogue?.takeIf { now - it.second < 24 * 3600_000L }?.let { return it.first }
        return catMutex.withLock {
            cachedCatalogue?.takeIf { System.currentTimeMillis() - it.second < 24 * 3600_000L }?.let { return@withLock it.first }
            val payload = runCatching {
                AnimeHttp.getText(client, WATCH_URL, mapOf("RSC" to "1"))
            }.getOrDefault("")
            val parsed = parseTimeline(payload)
            if (parsed.isNotEmpty()) cachedCatalogue = parsed to System.currentTimeMillis()
            parsed
        }
    }

    internal fun parseTimeline(payload: String): List<PaceEpisode> {
        val rawEps = mutableListOf<PaceEpisode>()
        val flightStream = if (payload.contains("__next_f.push")) {
            extractNextFlightFromHtml(payload).ifBlank { payload }
        } else {
            payload
        }
        var start = 0
        var counter = 1
        fun collect(el: kotlinx.serialization.json.JsonElement) {
            when (el) {
                is JsonObject -> {
                    val parts = el["parts"] as? JsonArray
                    val slug = flightText(el, "slug")
                    if (parts != null && slug != null) {
                        val arc = flightText(el, "title") ?: slug
                        val special = (el["special"] as? JsonPrimitive)?.booleanOrNull == true
                        parts.forEach { p ->
                            val po = p as? JsonObject ?: return@forEach
                            val partNum = (po["part"] as? JsonPrimitive)?.intOrNull ?: 1
                            val ownTitle = flightText(po, "title")
                            val prefix = if (special && partNum <= 1) arc else "$arc ${partNum.toString().padStart(2, '0')}"
                            val display = if (ownTitle == null || ownTitle.equals(prefix, true) || ownTitle.equals(arc, true)) prefix else "$prefix: $ownTitle"
                            val still = (po["stills"] as? JsonArray)?.firstNotNullOfOrNull { s ->
                                (s as? JsonObject)?.let { flightText(it, "src") }
                            }?.let { if (it.startsWith("/")) "https://onepace.net$it" else it }
                            val groups = (po["fileGroups"] as? JsonArray).orEmpty().mapNotNull { g ->
                                val go = g as? JsonObject ?: return@mapNotNull null
                                val files = (go["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                                    val io = item as? JsonObject ?: return@mapNotNull null
                                    val fid = flightText(io, "id")
                                    val href = flightText(io, "href")
                                    if (fid == null && href == null) return@mapNotNull null
                                    FileEntry(fid, href, (io["resolution"] as? JsonPrimitive)?.intOrNull)
                                }
                                if (files.isEmpty()) return@mapNotNull null
                                FileGroup(
                                    sub = flightText(go, "sub"),
                                    dub = flightText(go, "dub"),
                                    closedCaptions = flightText(go, "sub_accessibility") != null,
                                    variant = flightText(go, "variant"),
                                    files = files
                                )
                            }
                            if (groups.isNotEmpty()) {
                                rawEps += PaceEpisode(
                                    number = counter++,
                                    title = display,
                                    description = flightText(po, "description").orEmpty(),
                                    durationMin = 24,
                                    still = still,
                                    groups = groups
                                )
                            }
                        }
                    } else {
                        el.values.forEach(::collect)
                    }
                }
                is JsonArray -> el.forEach(::collect)
                else -> Unit
            }
        }
        while (start < flightStream.length) {
            val end = flightStream.indexOf('\n', start).let { if (it < 0) flightStream.length else it }
            val colon = flightStream.indexOf(':', start)
            val isJson = colon in start until end - 1 && (flightStream[colon + 1] == '[' || flightStream[colon + 1] == '{')
            if (isJson && flightStream.indexOf("\"fileGroups\"", colon) in colon until end) {
                runCatching { json.parseToJsonElement(flightStream.substring(colon + 1, end)) }.getOrNull()?.let(::collect)
            }
            start = end + 1
        }
        return rawEps
    }

    private fun extractNextFlightFromHtml(html: String): String {
        val sb = StringBuilder(minOf(html.length, 512 * 1024))
        val marker = "self.__next_f.push([1,\""
        var pos = 0
        while (pos < html.length) {
            val start = html.indexOf(marker, pos)
            if (start < 0) break
            val quoteStart = start + marker.length - 1
            var i = quoteStart + 1
            var escaped = false
            while (i < html.length) {
                val c = html[i]
                if (escaped) {
                    escaped = false
                } else if (c == '\\') {
                    escaped = true
                } else if (c == '"') {
                    break
                }
                i++
            }
            if (i >= html.length) break
            val decoded = runCatching {
                (json.parseToJsonElement(html.substring(quoteStart, i + 1)) as? JsonPrimitive)?.content
            }.getOrNull()
            if (decoded != null) sb.append(decoded)
            pos = i + 1
        }
        return sb.toString()
    }

    private fun flightText(obj: JsonObject, key: String): String? {
        val raw = (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
        return when {
            raw.startsWith("$$") -> raw.substring(1)
            raw.startsWith("$") -> null
            else -> raw.takeIf { it.isNotBlank() }
        }
    }

    companion object {
        const val SYNTHETIC_ID = "onepace"
        const val WATCH_URL = "https://onepace.net/en/watch"

        fun matchesQuery(query: String): Boolean {
            val norm = AnimeText.normalize(query)
            return norm.length >= 4 && (norm in "onepace" || "onepace" in norm || "onepiece" in norm)
        }
    }
}
