package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.di.AnimeOkHttp
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AniPmProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "anipm"

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val label = AnimeProviderCatalog.labelOf(id)
        val pkg = getJson("$BASE/api/anime/anipm-server/_packages?anilistId=${context.metadata.anilistId}")
            ?: return emptyList()
        val epEntry = ((pkg["episodes"] as? JsonObject)?.get(context.episode.toString()) as? JsonObject)
            ?: return emptyList()

        val channels = buildList {
            if ((epEntry["sub"] as? JsonPrimitive)?.booleanOrNull == true) add(AnimeAudio.SUB)
            if ((epEntry["dub"] as? JsonPrimitive)?.booleanOrNull == true) add(AnimeAudio.DUB)
        }
        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in channels) {
            runCatching { resolveChannel(label, context.metadata.anilistId, context.episode, audio) }
                .getOrNull()?.let { out += it }
        }
        return out
    }

    private suspend fun resolveChannel(
        label: String,
        anilistId: Int,
        episode: Int,
        audio: AnimeAudio
    ): AnimeResolvedStream? {
        val channel = audio.key
        val bootstrap = getJson("$BASE/api/anime/playback-bootstrap/anilist/$anilistId?ep=$episode&lang=$channel&core=0")
            ?: return null
        if (bootstrap.str("effectiveLanguage") != channel) return null
        val selection = bootstrap.str("settlarSelection") ?: return null
        val sessionUrl = "$BASE/api/anime/settlar/session".toHttpUrl().newBuilder()
            .addQueryParameter("selection", selection)
            .addQueryParameter("provider", "anipm")
            .addQueryParameter("ep", episode.toString())
            .addQueryParameter("channel", channel)
            .addQueryParameter("telemetry", "0")
            .build().toString()
        val embedUrl = getJson(sessionUrl)?.str("embedUrl") ?: return null
        val token = embedUrl.toHttpUrl().queryParameter("t") ?: return null
        val embedSession = "$EMBED/api/embed/session".toHttpUrl().newBuilder()
            .addQueryParameter("t", token).build().toString()
        val session = getJson(embedSession) ?: return null
        val source = session.str("source")?.takeIf { it.startsWith("https://") } ?: return null
        val kind = when (session.str("kind")?.lowercase()) {
            "dash" -> AnimeStreamKind.DASH
            "mp4" -> AnimeStreamKind.MP4
            else -> AnimeStreamKind.HLS
        }
        val subs = (session["subtitles"] as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val u = obj.str("url")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
            val lang = obj.str("srclang").orEmpty()
            SubtitleTrackDto(
                language = AnimeText.normalizeLang(lang),
                label = obj.str("label") ?: "Subtitles",
                src = u
            )
        }.distinctBy { it.src }

        val skips = parseSkip(bootstrap["skip"] as? JsonObject)
        return AnimeResolvedStream(
            providerId = id,
            providerLabel = label,
            url = source,
            kind = kind,
            audio = audio,
            qualityLabel = "HD",
            subtitles = subs,
            skips = skips
        )
    }

    private fun parseSkip(skipObj: JsonObject?): List<SkipSegment> {
        if (skipObj == null) return emptyList()
        val out = mutableListOf<SkipSegment>()
        (skipObj["op"] as? JsonObject)?.let { op ->
            val s = op.doubleVal("start")
            val e = op.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("intro", s, e)
        }
        (skipObj["ed"] as? JsonObject)?.let { ed ->
            val s = ed.doubleVal("start")
            val e = ed.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("credits", s, e)
        }
        return out
    }

    private suspend fun getJson(url: String): JsonObject? {
        val res = AnimeHttp.getRaw(client, url, mapOf("Accept" to "application/json"), UA)
        if (!res.isSuccessful) return null
        return runCatching { json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
    }

    private companion object {
        const val BASE = "https://ani.pm"
        const val EMBED = "https://embed.settlar.io"
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Mobile Safari/537.36"
    }
}

@Singleton
class AniChanProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "anichan"

    private data class Session(val cookie: String, val expiresAtMs: Long)
    @Volatile private var session: Session? = null
    private val sessionMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val label = AnimeProviderCatalog.labelOf(id)
        val avail = getJson("$BASE/api/watch/episodes?anilistId=${context.metadata.anilistId}", null).second
            ?: return emptyList()
        val epCount = avail.intVal("episodes") ?: 0
        if (context.episode > epCount && epCount > 0) return emptyList()
        val dubAvail = (avail["dubAvailable"] as? JsonPrimitive)?.booleanOrNull == true
        val categories = if (dubAvail) listOf(AnimeAudio.SUB, AnimeAudio.DUB) else listOf(AnimeAudio.SUB)

        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in categories) {
            val servers = fetchServers(context.metadata.anilistId, context.episode, audio.key)
            val usable = servers.mapNotNull { it as? JsonObject }
                .filterNot {
                    val name = it.str("name").orEmpty()
                    name.startsWith("megaplay", true) || name.equals("vidhawk", true)
                }
                .filter { !it.str("stream").isNullOrBlank() }
                .sortedBy { it.intVal("rank") ?: Int.MAX_VALUE }
            if (usable.isEmpty()) continue

            val subs = (usable.first()["subtitles"] as? JsonArray).orEmpty().mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val rawUrl = obj.str("url") ?: return@mapNotNull null
                val trackLabel = obj.str("lang") ?: "Subtitles"
                SubtitleTrackDto(
                    language = AnimeText.normalizeLang(trackLabel),
                    label = trackLabel,
                    src = absolutize(rawUrl)
                )
            }.distinctBy { it.src }

            for (srv in usable) {
                val streamUrl = absolutize(srv.str("stream").orEmpty())
                val qLabel = srv.str("label")?.trim()?.trimStart('•', '-', ' ')?.trim()
                    ?: srv.str("name") ?: "Server"
                out += AnimeResolvedStream(
                    providerId = id,
                    providerLabel = label,
                    url = streamUrl,
                    kind = AnimeStreamKind.HLS,
                    audio = audio,
                    qualityLabel = qLabel,
                    subtitles = subs
                )
            }
        }
        return out
    }

    private suspend fun fetchServers(anilistId: Int, ep: Int, category: String): JsonArray {
        val url = "$BASE/api/watch/servers?anilistId=$anilistId&ep=$ep&category=$category"
        var (code, body) = getJson(url, ensureSession())
        if (code == 401) {
            sessionMutex.withLock { session = null }
            val retry = getJson(url, ensureSession())
            code = retry.first
            body = retry.second
        }
        if (code !in 200..299) return JsonArray(emptyList())
        return (body?.get("servers") as? JsonArray) ?: JsonArray(emptyList())
    }

    private suspend fun ensureSession(): String = sessionMutex.withLock {
        val now = System.currentTimeMillis()
        session?.takeIf { now < it.expiresAtMs }?.let { return@withLock it.cookie }
        val res = AnimeHttp.postText(
            client = client,
            url = "$BASE/api/watch/session",
            body = """{"token":""}""".toRequestBody(AnimeHttp.JSON_MEDIA_TYPE),
            headers = mapOf("Referer" to "$BASE/")
        )
        if (!res.isSuccessful) error("AniChan session HTTP ${res.code}")
        val cookie = res.headers.values("Set-Cookie")
            .firstOrNull { it.startsWith("anichan_ws=") }
            ?.substringBefore(';')
            ?: error("AniChan missing session cookie")
        val expSec = runCatching { json.parseToJsonElement(res.text) as? JsonObject }
            .getOrNull()?.doubleVal("exp")?.toLong()
        val expMs = if (expSec != null) expSec * 1000L - 60_000L else now + 7_140_000L
        session = Session(cookie, expMs)
        cookie
    }

    private suspend fun getJson(url: String, cookie: String?): Pair<Int, JsonObject?> {
        val hdrs = buildMap {
            put("Accept", "application/json")
            put("Referer", "$BASE/")
            cookie?.let { put("Cookie", it) }
        }
        val res = AnimeHttp.getRaw(client, url, hdrs)
        val obj = runCatching { json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
        return res.code to obj
    }

    private fun absolutize(url: String): String {
        val abs = if (url.startsWith("/")) "$BASE$url" else url
        return abs.replace(" ", "%20")
    }

    private companion object {
        const val BASE = "https://anichan.to"
    }
}

@Singleton
class ZokoProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "zoko"

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val malId = context.metadata.malId?.takeIf { it > 0 } ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            runCatching { resolveTrack(label, malId, context.episode, audio) }
                .getOrNull()?.let { out += it }
        }
        return out
    }

    private suspend fun resolveTrack(
        label: String,
        malId: Int,
        episode: Int,
        audio: AnimeAudio
    ): AnimeResolvedStream? {
        val html = AnimeHttp.getText(client, "$BASE/stream/mal/$malId/$episode/${audio.key}")
        val blob = PAYLOAD_REGEX.find(html)?.groupValues?.get(1) ?: return null
        val bytes = blob.decodeBase64()?.toByteArray() ?: return null
        val key = XOR_KEY
        for (i in bytes.indices) {
            bytes[i] = (bytes[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        val payload = runCatching {
            json.parseToJsonElement(String(bytes, Charsets.UTF_8)) as? JsonObject
        }.getOrNull() ?: return null
        val src = payload.str("src")?.takeIf { it.startsWith("http") } ?: return null
        val subs = (payload["subtitles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .filter { !it.str("src").isNullOrBlank() }
            .sortedByDescending { (it["default"] as? JsonPrimitive)?.booleanOrNull == true }
            .map { tr ->
                val lbl = tr.str("label") ?: "Subtitles"
                SubtitleTrackDto(
                    language = AnimeText.normalizeLang(lbl),
                    label = lbl,
                    src = tr.str("src").orEmpty()
                )
            }.distinctBy { it.src }
        val skips = parseSkip(payload["skip"] as? JsonObject)
        return AnimeResolvedStream(
            providerId = id,
            providerLabel = label,
            url = src,
            kind = AnimeStreamKind.HLS,
            audio = audio,
            qualityLabel = "1080p",
            headers = mapOf("Referer" to "$BASE/", "Origin" to BASE),
            subtitles = subs,
            skips = skips
        )
    }

    private fun parseSkip(skipObj: JsonObject?): List<SkipSegment> {
        if (skipObj == null) return emptyList()
        val out = mutableListOf<SkipSegment>()
        (skipObj["intro"] as? JsonObject)?.let { i ->
            val s = i.doubleVal("start")
            val e = i.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("intro", s, e)
        }
        (skipObj["outro"] as? JsonObject)?.let { o ->
            val s = o.doubleVal("start")
            val e = o.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("credits", s, e)
        }
        return out
    }

    private companion object {
        const val BASE = "https://zokoanime.video"
        val XOR_KEY = "otaku-embed-v1".toByteArray(Charsets.US_ASCII)
        val PAYLOAD_REGEX = Regex("""window\.__P\s*=\s*"([A-Za-z0-9+/=]+)"""")
    }
}

@Singleton
class AniDbAppProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "anidbapp"

    private val postIdCache = ConcurrentHashMap<Int, Int>()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val postId = resolvePostId(context.metadata) ?: return emptyList()
        val epsJson = runCatching {
            json.parseToJsonElement(playGet("anime/$postId/episodes"))
        }.getOrNull() ?: return emptyList()
        val episodes = ((epsJson as? JsonObject)?.get("list") as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val epId = o.intVal("id") ?: return@mapNotNull null
            val num = o.intVal("number") ?: return@mapNotNull null
            epId to num
        }.sortedBy { it.second }
        if (episodes.isEmpty()) return emptyList()

        val expected = context.metadata.expectedEpisodeCount ?: 0
        val minNum = episodes.first().second
        val maxNum = episodes.last().second
        val offset = if (expected > 0 && (minNum > expected || (minNum > 1 && maxNum - minNum + 1 >= expected))) minNum - 1 else 0
        val target = episodes.firstOrNull { it.second == context.episode + offset } ?: return emptyList()

        val srvsJson = runCatching {
            json.parseToJsonElement(playGet("episode/${target.first}/servers"))
        }.getOrNull() ?: return emptyList()
        val servers = ((srvsJson as? JsonObject)?.get("list") as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val lang = o.str("lang")?.lowercase() ?: return@mapNotNull null
            val path = o.str("id") ?: return@mapNotNull null
            lang to path
        }.distinctBy { it.second }

        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val match = servers.firstOrNull { it.first == audio.key }
                ?: servers.firstOrNull { it.second.endsWith(if (audio == AnimeAudio.DUB) "/eng" else "/jpn") }
                ?: continue
            val linkJson = runCatching {
                json.parseToJsonElement(playGet("episode/${match.second}/iframe")) as? JsonObject
            }.getOrNull()
            val link = linkJson?.str("link")?.takeIf { it.startsWith("http") } ?: continue
            out += AnimeResolvedStream(
                providerId = id,
                providerLabel = label,
                url = link,
                kind = AnimeStreamKind.HLS,
                audio = audio,
                qualityLabel = if (audio == AnimeAudio.DUB) "English" else "Japanese"
            )
        }
        return out
    }

    private suspend fun resolvePostId(meta: com.zenflix.core.model.AnimeMetadataInfo): Int? {
        postIdCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(4)
        // Try primary site first
        val exact = runCatching {
            val candidates = linkedMapOf<String, Pair<Int, String>>()
            for (t in titles) {
                val res = AnimeHttp.getRaw(
                    client,
                    "$BASE/search/suggestions?q=${AnimeText.urlEncode(t)}",
                    mapOf("Referer" to "$BASE/home", "X-Requested-With" to "XMLHttpRequest"),
                    UA
                )
                if (!res.isSuccessful || !res.finalUrl.contains("anidb.app")) continue
                Regex("""<a\b[^>]*\bdata-search-item\b[^>]*>[\s\S]*?</a>""", RegexOption.IGNORE_CASE)
                    .findAll(res.text).forEach { m ->
                        val href = AnimeText.attr(m.value, "href")
                        val slug = Regex("""/anime/([^/?#]+)""").find(href)?.groupValues?.get(1) ?: return@forEach
                        val siteId = Regex("""-(\d+)$""").find(slug)?.groupValues?.get(1)?.toIntOrNull() ?: return@forEach
                        val title = AnimeText.stripTags(m.value).ifBlank { slug }
                        candidates.putIfAbsent(slug, siteId to title)
                    }
            }
            val ordered = candidates.entries.sortedByDescending { (_, pair) ->
                titles.maxOfOrNull { AnimeText.titleSelectionScore(it, pair.second) } ?: 0.0
            }.take(5)
            for ((slug, pair) in ordered) {
                val page = AnimeHttp.getText(client, "$BASE/anime/$slug", mapOf("Referer" to "$BASE/home"), UA)
                val al = Regex("""https://anilist\.co/anime/(\d+)""").find(page)?.groupValues?.get(1)?.toIntOrNull()
                val mal = Regex("""https://myanimelist\.net/anime/(\d+)""").find(page)?.groupValues?.get(1)?.toIntOrNull()
                if (al == meta.anilistId || (al == null && meta.malId != null && mal == meta.malId)) {
                    return@runCatching POST_ID_BASE + pair.first
                }
            }
            null
        }.getOrNull()

        if (exact != null) {
            postIdCache[meta.anilistId] = exact
            return exact
        }

        // Catalogue API fallback
        val fallback = runCatching {
            val ids = titles.firstNotNullOfOrNull { t ->
                val raw = AnimeHttp.getText(client, "$CATALOGUE_API/search?query=${AnimeText.urlEncode(t)}&page=1", userAgent = UA)
                val obj = json.parseToJsonElement(raw) as? JsonObject
                (obj?.get("posts") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.intVal("id") }.takeIf { it.isNotEmpty() }
            } ?: return@runCatching null
            val year = meta.seasonYear ?: meta.startYear
            val posts = ids.take(5).mapNotNull { pid ->
                val raw = runCatching { AnimeHttp.getText(client, "$CATALOGUE_API/post?id=$pid", userAgent = UA) }.getOrNull() ?: return@mapNotNull null
                val p = json.parseToJsonElement(raw) as? JsonObject ?: return@mapNotNull null
                val pTitle = p.str("title") ?: return@mapNotNull null
                val pYear = p.str("premiered")?.let { Regex("""\b(\d{4})\b""").find(it)?.groupValues?.get(1)?.toIntOrNull() }
                if (year != null && pYear != null && kotlin.math.abs(year - pYear) > 1) return@mapNotNull null
                pid to pTitle
            }
            posts.maxByOrNull { (_, pt) -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, pt) } ?: 0.0 }
                ?.takeIf { (_, pt) -> (titles.maxOfOrNull { AnimeText.titleSelectionScore(it, pt) } ?: 0.0) >= 0.28 }
                ?.first
        }.getOrNull()

        if (fallback != null) postIdCache[meta.anilistId] = fallback
        return fallback
    }

    private suspend fun playGet(path: String): String =
        AnimeHttp.getText(
            client,
            "$PLAY_API/$path",
            mapOf("Referer" to "https://play.app/", "X-Requested-With" to "PLAY", "Accept" to "application/json"),
            UA
        )

    private companion object {
        const val BASE = "https://anidb.app"
        const val PLAY_API = "https://play.anidb.app/api"
        const val CATALOGUE_API = "https://anilab2.amdapi.click/api"
        const val POST_ID_BASE = 1_000_000_000
        const val UA = "Miruro Android/1.0"
    }
}

@Singleton
class AnimeOnsenProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "animeonsen"

    private val entryCache = ConcurrentHashMap<Int, String>()
    @Volatile private var searchToken: String? = null
    @Volatile private var apiToken: Pair<String, Long>? = null
    private val tokenMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val contentId = resolveContentId(context.metadata) ?: return emptyList()
        val videoObj = apiGet("content/$contentId/video/${context.episode}") ?: return emptyList()
        val uriObj = videoObj["uri"] as? JsonObject ?: return emptyList()
        val streamUrl = uriObj.str("stream") ?: return emptyList()
        val headers = mapOf("Referer" to "$BASE/", "Origin" to BASE)
        val subs = (uriObj["subtitles"] as? JsonObject).orEmpty().mapNotNull { (tag, v) ->
            val u = (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            SubtitleTrackDto(
                language = tag.substringBefore('-').lowercase().ifBlank { "und" },
                label = LOCALE_LABELS[tag] ?: tag,
                src = u,
                mimeType = "text/x-ssa",
                headers = headers
            )
        }.sortedWith(compareByDescending<SubtitleTrackDto> { it.language == "en" }.thenBy { it.label })

        val skips = buildList {
            val epMeta = ((videoObj["metadata"] as? JsonObject)?.get("episode") as? JsonArray)?.getOrNull(1) as? JsonObject
            val s = epMeta?.doubleVal("skipIntro_s")
            val e = epMeta?.doubleVal("skipIntro_e")
            if (s != null && e != null && e > s) add(SkipSegment("intro", s, e))
        }

        return listOf(
            AnimeResolvedStream(
                providerId = id,
                providerLabel = AnimeProviderCatalog.labelOf(id),
                url = streamUrl,
                kind = AnimeStreamKind.DASH,
                audio = AnimeAudio.SUB,
                qualityLabel = "DASH",
                headers = headers,
                subtitles = subs,
                skips = skips
            )
        )
    }

    private suspend fun resolveContentId(meta: com.zenflix.core.model.AnimeMetadataInfo): String? {
        entryCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val hits = titles.flatMap { q ->
            runCatching {
                val payload = buildJsonObject { put("q", q) }.toString()
                val hdrs = mapOf(
                    "Authorization" to "Bearer ${getSearchToken()}",
                    "Referer" to "$BASE/",
                    "Origin" to BASE,
                    "Accept" to "application/json"
                )
                val obj = AnimeHttp.postJson(client, json, SEARCH_URL, payload, hdrs) as? JsonObject
                (obj?.get("hits") as? JsonArray).orEmpty().mapNotNull { el ->
                    val h = el as? JsonObject ?: return@mapNotNull null
                    val cid = h.str("content_id") ?: return@mapNotNull null
                    val hitTitles = listOfNotNull(h.str("content_title"), h.str("content_title_en"), h.str("content_title_jp"))
                    cid to hitTitles
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }
        if (hits.isEmpty()) return null

        val malId = meta.malId
        val matched = if (malId != null) {
            hits.take(3).firstOrNull { (cid, _) ->
                apiGet("content/$cid/extensive")?.intVal("mal_id") == malId
            }?.first
        } else {
            hits.maxByOrNull { (_, ht) ->
                ht.maxOfOrNull { c -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, c) } ?: 0.0 } ?: 0.0
            }?.takeIf { (_, ht) ->
                (ht.maxOfOrNull { c -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, c) } ?: 0.0 } ?: 0.0) >= 0.6
            }?.first
        } ?: return null

        entryCache[meta.anilistId] = matched
        return matched
    }

    private suspend fun apiGet(path: String): JsonObject? {
        val hdrs = mapOf(
            "Authorization" to "Bearer ${getApiToken()}",
            "Referer" to "$BASE/",
            "Origin" to BASE,
            "Accept" to "application/json"
        )
        val res = AnimeHttp.getRaw(client, "$API_URL/$path", hdrs)
        if (!res.isSuccessful) return null
        return runCatching { json.parseToJsonElement(res.text) as? JsonObject }.getOrNull()
    }

    private suspend fun getSearchToken(): String = tokenMutex.withLock {
        searchToken?.let { return@withLock it }
        val html = AnimeHttp.getText(client, "$BASE/", mapOf("Referer" to "$BASE/"))
        val token = (Regex("""<meta[^>]*\bname=["']ao-search-token["'][^>]*\bcontent=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(html)
            ?: Regex("""<meta[^>]*\bcontent=["']([^"']+)["'][^>]*\bname=["']ao-search-token["']""", RegexOption.IGNORE_CASE).find(html))
            ?.groupValues?.get(1)
            ?: error("AnimeOnsen search token missing")
        searchToken = token
        token
    }

    private suspend fun getApiToken(): String = tokenMutex.withLock {
        val now = System.currentTimeMillis()
        apiToken?.takeIf { now < it.second }?.let { return@withLock it.first }
        val form = "client_id=$CLIENT_ID&client_secret=$CLIENT_SECRET&grant_type=client_credentials"
        val res = AnimeHttp.postText(
            client,
            TOKEN_URL,
            form.toRequestBody(AnimeHttp.FORM_MEDIA_TYPE),
            mapOf("Referer" to "$BASE/", "Origin" to BASE)
        )
        if (!res.isSuccessful) error("AnimeOnsen token HTTP ${res.code}")
        val obj = json.parseToJsonElement(res.text) as? JsonObject ?: error("Invalid token JSON")
        val token = obj.str("access_token") ?: error("Missing access_token")
        val expSec = obj.intVal("expires_in") ?: 3600
        apiToken = token to (now + expSec * 1000L - 60_000L)
        token
    }

    private companion object {
        const val BASE = "https://www.animeonsen.xyz"
        const val API_URL = "https://api.animeonsen.xyz/v4"
        const val SEARCH_URL = "https://search.animeonsen.xyz/indexes/content/search"
        const val TOKEN_URL = "https://auth.animeonsen.xyz/oauth/token"
        const val CLIENT_ID = "f296be26-28b5-4358-b5a1-6259575e23b7"
        const val CLIENT_SECRET = "349038c4157d0480784753841217270c3c5b35f4281eaee029de21cb04084235"
        val LOCALE_LABELS = mapOf(
            "ar-ME" to "Arabic", "de-DE" to "German", "en-US" to "English",
            "es-ES" to "Spanish", "es-LA" to "Spanish (Latin America)",
            "fr-FR" to "French", "it-IT" to "Italian", "pt-BR" to "Portuguese (Brazil)",
            "ru-RU" to "Russian"
        )
    }
}

@Singleton
class KickAssAnimeProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "kaa"

    private data class Show(val slug: String, val title: String, val locales: Set<String>, val year: Int?)
    private val showCache = boundedLruMap<Int, Show>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val show = resolveShow(context.metadata) ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        val audiosToTry = buildList {
            if (show.locales.isEmpty() || "ja-JP" in show.locales) add(AnimeAudio.SUB to "ja-JP")
            if ("en-US" in show.locales) add(AnimeAudio.DUB to "en-US")
        }

        for ((audio, locale) in audiosToTry) {
            runCatching {
                val epPage = AnimeHttp.getJson(
                    client,
                    json,
                    "$API/show/${show.slug}/episodes?ep=${context.episode}&lang=$locale",
                    mapOf("Referer" to "$BASE/")
                ) as? JsonObject ?: return@runCatching null
                val epList = ((epPage["result"] as? JsonArray) ?: (epPage["episodes"] as? JsonArray)).orEmpty()
                val row = epList.mapNotNull { it as? JsonObject }.firstOrNull {
                    it.doubleVal("episode_number")?.toInt() == context.episode
                } ?: return@runCatching null
                val epSlug = row.str("slug") ?: return@runCatching null
                val detail = AnimeHttp.getJson(
                    client,
                    json,
                    "$API/show/${show.slug}/episode/ep-${context.episode}-$epSlug",
                    mapOf("Referer" to "$BASE/")
                ) as? JsonObject ?: return@runCatching null
                val servers = (detail["servers"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val playerUrl = servers.firstOrNull {
                    val n = it.str("name").orEmpty()
                    val s = it.str("src").orEmpty()
                    n.equals("VidStreaming", true) || s.contains("source=vidstream", true)
                }?.str("src") ?: return@runCatching null

                val playerId = URI(playerUrl).rawQuery.orEmpty().split('&').firstNotNullOfOrNull { p ->
                    val kv = p.split('=', limit = 2)
                    kv.getOrNull(1)?.takeIf { kv.firstOrNull() == "id" && it.isNotBlank() }
                } ?: return@runCatching null

                val playerHtml = runCatching {
                    AnimeHttp.getText(client, playerUrl, mapOf("Referer" to "$BASE/"))
                }.getOrDefault("")
                val subs = parseSubtitles(playerHtml)

                AnimeResolvedStream(
                    providerId = id,
                    providerLabel = label,
                    url = "$HLS_BASE/$playerId/master.m3u8",
                    kind = AnimeStreamKind.HLS,
                    audio = audio,
                    qualityLabel = if (audio == AnimeAudio.DUB) "English" else "Japanese",
                    headers = mapOf("Referer" to "$PLAYER_ORIGIN/", "Origin" to PLAYER_ORIGIN),
                    subtitles = subs,
                    isMultiAudio = true
                )
            }.getOrNull()?.let { out += it }
        }
        return out
    }

    private suspend fun resolveShow(meta: com.zenflix.core.model.AnimeMetadataInfo): Show? {
        showCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val payload = buildJsonObject { put("query", q) }.toString()
                val root = AnimeHttp.postJson(
                    client, json, "$API/fsearch", payload,
                    mapOf("Referer" to "$BASE/")
                ) as? JsonObject
                (root?.get("result") as? JsonArray).orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val slug = o.str("slug") ?: return@mapNotNull null
                    val title = o.str("title_en") ?: o.str("title") ?: slug
                    val locales = (o["locales"] as? JsonArray).orEmpty()
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    Show(slug, title, locales, o.intVal("year"))
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.slug }

        val best = candidates.maxByOrNull { c ->
            var s = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, c.title) } ?: 0.0
            if (meta.seasonYear != null && c.year != null) {
                s *= if (meta.seasonYear == c.year) 1.15 else 0.55
            }
            s.coerceAtMost(1.0)
        } ?: return null

        val score = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, best.title) } ?: 0.0
        if (score < 0.28) return null
        showCache[meta.anilistId] = best
        return best
    }

    private fun parseSubtitles(html: String): List<SubtitleTrackDto> {
        val decoded = AnimeText.decodeEntities(html)
        return Regex(""""language":\[0,"([^"]*)"\],"name":\[0,"([^"]*)"\],"src":\[0,"([^"]+\.vtt)"\]""", RegexOption.IGNORE_CASE)
            .findAll(decoded).map { m ->
                val lang = m.groupValues[1].ifBlank { "und" }
                val lbl = m.groupValues[2].ifBlank { lang }
                SubtitleTrackDto(language = AnimeText.normalizeLang(lang), label = lbl, src = m.groupValues[3])
            }.distinctBy { it.src }.toList()
    }

    private companion object {
        const val BASE = "https://kaa.lt"
        const val API = "$BASE/api"
        const val PLAYER_ORIGIN = "https://krussdomi.com"
        const val HLS_BASE = "https://hls.krussdomi.com/manifest"
    }
}

@Singleton
class UniqueStreamProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "uniquestream"

    private data class Season(val contentId: String, val title: String, val epCount: Int?, val malId: String?)
    private data class Ep(val number: Int, val contentId: String, val locales: Set<String>)
    private val catalogCache = boundedLruMap<Int, List<Ep>>(48)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val episodes = getEpisodes(context.metadata)
        val ep = episodes.firstOrNull { it.number == context.episode } ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        val audios = buildList {
            if ("ja-JP" in ep.locales || ep.locales.isEmpty()) add(AnimeAudio.SUB to "ja-JP")
            if ("en-US" in ep.locales) add(AnimeAudio.DUB to "en-US")
        }
        for ((audio, locale) in audios) {
            runCatching {
                val root = AnimeHttp.getJson(
                    client, json,
                    "$BASE/episode/${ep.contentId}/media/hls/$locale",
                    mapOf("Accept" to "application/json"),
                    UA
                ) as? JsonObject ?: return@runCatching null
                val hls = root["hls"] as? JsonObject ?: return@runCatching null
                val mediaId = root.str("media_id")
                val clean = hls.str("playlist")
                val hardSubEn = (hls["hard_subs"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                    .firstOrNull { it.str("locale") == "en-US" }?.str("playlist")
                val subs = (hls["subtitles"] as? JsonArray).orEmpty().mapNotNull { el ->
                    val s = el as? JsonObject ?: return@mapNotNull null
                    val u = s.str("url") ?: return@mapNotNull null
                    val l = s.str("language") ?: "Subtitle"
                    SubtitleTrackDto(
                        language = AnimeText.normalizeLang(l),
                        label = l,
                        src = u,
                        mimeType = s.str("mimeType")
                    )
                }
                val chosenUrl = when {
                    audio == AnimeAudio.DUB -> clean ?: hardSubEn
                    clean != null && subs.isNotEmpty() -> clean
                    else -> hardSubEn ?: clean
                } ?: return@runCatching null

                AnimeResolvedStream(
                    providerId = id,
                    providerLabel = label,
                    url = chosenUrl,
                    kind = AnimeStreamKind.HLS,
                    audio = audio,
                    qualityLabel = "Auto",
                    subtitles = if (chosenUrl == clean) subs else emptyList(),
                    playlistKey = mediaId?.let { "uniquestream:$it" }
                )
            }.getOrNull()?.let { out += it }
        }
        return out
    }

    private suspend fun getEpisodes(meta: com.zenflix.core.model.AnimeMetadataInfo): List<Ep> {
        catalogCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        var seriesIds: List<Pair<String, String>> = emptyList()
        for (q in titles) {
            val res = runCatching {
                val root = AnimeHttp.getJson(client, json, "$BASE/search?query=${AnimeText.urlEncode(q)}&limit=20", userAgent = UA) as? JsonObject
                (root?.get("series") as? JsonArray).orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val cid = o.str("content_id") ?: return@mapNotNull null
                    cid to (o.str("title") ?: cid)
                }
            }.getOrDefault(emptyList())
            if (res.isNotEmpty()) {
                seriesIds = res
                break
            }
        }
        if (seriesIds.isEmpty()) return emptyList()

        val ranked = seriesIds.sortedByDescending { (_, t) ->
            titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
        }.take(4)

        val malStr = meta.malId?.toString()
        val allSeasons = mutableListOf<Season>()
        for ((cid, _) in ranked) {
            runCatching {
                val sRoot = AnimeHttp.getJson(client, json, "$BASE/series/$cid", userAgent = UA) as? JsonObject
                (sRoot?.get("seasons") as? JsonArray).orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val scid = o.str("content_id") ?: return@mapNotNull null
                    Season(scid, o.str("title").orEmpty(), o.intVal("episode_count"), o.str("mal_id"))
                }.let { allSeasons += it }
            }
            if (malStr != null && allSeasons.any { it.malId == malStr }) break
        }
        val distinctSeasons = allSeasons.distinctBy { it.contentId }
        if (distinctSeasons.isEmpty()) return emptyList()

        val selected = when {
            malStr != null && distinctSeasons.any { it.malId == malStr } ->
                listOf(distinctSeasons.first { it.malId == malStr })
            else -> {
                val best = distinctSeasons.maxByOrNull { s ->
                    titles.maxOfOrNull { AnimeText.titleSelectionScore(it, s.title) } ?: 0.0
                }
                val bestScore = best?.let { s -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, s.title) } ?: 0.0 } ?: 0.0
                if (best != null && bestScore >= 0.5) listOf(best) else distinctSeasons
            }
        }

        val out = mutableListOf<Ep>()
        var budget = 15
        for (s in selected) {
            if (budget <= 0) break
            var page = 1
            var fetched = 0
            while (budget > 0) {
                budget--
                val arr = runCatching {
                    AnimeHttp.getJson(client, json, "$BASE/season/${s.contentId}/episodes?limit=20&page=$page", userAgent = UA) as? JsonArray
                }.getOrNull() ?: break
                arr.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    if ((o["is_clip"] as? JsonPrimitive)?.booleanOrNull == true) return@mapNotNull null
                    val num = o.doubleVal("episode_number") ?: return@mapNotNull null
                    if (num < 1.0 || num % 1.0 != 0.0) return@mapNotNull null
                    val cid = o.str("content_id") ?: return@mapNotNull null
                    val locs = (o["audio_locales"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
                    Ep(num.toInt(), cid, locs)
                }.let { out += it }
                fetched += arr.size
                if (arr.size < 20 || (s.epCount != null && fetched >= s.epCount)) break
                page++
            }
        }
        val distinctEps = out.distinctBy { it.number }
        if (distinctEps.isNotEmpty()) catalogCache[meta.anilistId] = distinctEps
        return distinctEps
    }

    private companion object {
        const val BASE = "https://anime.uniquestream.net/api/v1"
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    }
}
