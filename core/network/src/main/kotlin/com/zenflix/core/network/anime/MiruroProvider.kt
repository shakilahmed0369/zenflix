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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MiruroCatalogService @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) {
    data class ProviderConfig(
        val key: String,
        val label: String,
        val visible: Boolean,
        val parent: String?,
        val isEmbed: Boolean
    )

    data class TitleRecord(val id: String, val subCount: Int?, val dubCount: Int?)
    data class PlayCacheEntry(val payload: JsonObject, val skips: List<SkipSegment>, val fetchedAtMs: Long)

    @Volatile private var preferredOrigin: String? = null
    @Volatile private var cachedConfig: Pair<Long, List<ProviderConfig>>? = null
    private val configMutex = Mutex()
    private val titleCache = ConcurrentHashMap<Int, TitleRecord>()
    private val episodeSkipCache = ConcurrentHashMap<String, Map<Int, List<SkipSegment>>>()
    private val playCache = ConcurrentHashMap<String, PlayCacheEntry>()
    private val playMutexes = ConcurrentHashMap<String, Mutex>()

    suspend fun resolveForProviders(
        providerIds: Set<String>,
        anilistId: Int,
        episode: Int
    ): Map<String, List<AnimeResolvedStream>> {
        if (providerIds.isEmpty()) return emptyMap()
        val cfg = getConfig()
        val title = getTitle(anilistId) ?: return emptyMap()
        val play = getPlayPayload(title.id, episode) ?: return emptyMap()
        val skips = getEpisodeSkips(title.id, episode)

        val result = LinkedHashMap<String, List<AnimeResolvedStream>>()
        for (pid in providerIds) {
            val streams = extractStreamsForProvider(cfg, pid, play, skips)
            if (streams.isNotEmpty()) {
                result[pid] = streams
            }
        }
        return result
    }

    private suspend fun getConfig(): List<ProviderConfig> {
        val now = System.currentTimeMillis()
        cachedConfig?.takeIf { now - it.first < CONFIG_TTL_MS }?.let { return it.second }
        return configMutex.withLock {
            cachedConfig?.takeIf { now - it.first < CONFIG_TTL_MS }?.let { return@withLock it.second }
            val text = runCatching { apiGet("config") }.getOrNull().orEmpty()
            val parsed = parseConfig(text)
            if (parsed.isNotEmpty()) {
                cachedConfig = now to parsed
            }
            parsed
        }
    }

    private suspend fun getTitle(anilistId: Int): TitleRecord? {
        titleCache[anilistId]?.let { return it }
        val text = runCatching {
            apiGet("v1/anime", mapOf("anilist_id_in" to anilistId.toString(), "limit" to "100"))
        }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
        val first = (root["data"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val id = first.str("id") ?: return null
        val counts = first["episode_counts"] as? JsonObject
        val record = TitleRecord(id, counts?.intVal("sub"), counts?.intVal("dub"))
        titleCache[anilistId] = record
        return record
    }

    private suspend fun getEpisodeSkips(titleId: String, episode: Int): List<SkipSegment> {
        val cached = episodeSkipCache[titleId]
        if (cached != null) return cached[episode].orEmpty()

        val skipsMap = HashMap<Int, List<SkipSegment>>()
        var cursor: String? = null
        var pages = 0
        do {
            val query = buildMap {
                put("limit", "10000")
                cursor?.let { put("cursor", it) }
            }
            val text = runCatching { apiGet("v1/anime/$titleId/episodes", query) }.getOrNull() ?: break
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: break
            (root["data"] as? JsonArray).orEmpty().forEach { el ->
                val obj = el as? JsonObject ?: return@forEach
                if (obj.str("kind")?.equals("regular", ignoreCase = true) == false) return@forEach
                val num = obj.doubleVal("episode_number") ?: return@forEach
                if (num % 1.0 != 0.0) return@forEach
                val epNum = num.toInt()
                val segs = parseSkips(obj["skip_times"] as? JsonArray)
                if (segs.isNotEmpty()) skipsMap[epNum] = segs
            }
            val hasMore = (root["has_more"] as? JsonPrimitive)?.booleanOrNull == true
            cursor = if (hasMore) root.str("next_cursor") else null
            pages++
        } while (cursor != null && pages < 5)

        if (skipsMap.isNotEmpty()) {
            episodeSkipCache[titleId] = skipsMap
        }
        return skipsMap[episode].orEmpty()
    }

    private suspend fun getPlayPayload(titleId: String, episode: Int): JsonObject? {
        val key = "$titleId:$episode"
        val now = System.currentTimeMillis()
        playCache[key]?.takeIf { now - it.fetchedAtMs < PLAY_TTL_MS }?.let { return it.payload }
        val lock = playMutexes.getOrPut(key) { Mutex() }
        return lock.withLock {
            playCache[key]?.takeIf { System.currentTimeMillis() - it.fetchedAtMs < PLAY_TTL_MS }
                ?.let { return@withLock it.payload }
            val text = runCatching { apiGet("v1/anime/$titleId/episodes/$episode/play") }.getOrNull()
                ?: return@withLock null
            val obj = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
                ?: return@withLock null
            playCache[key] = PlayCacheEntry(obj, emptyList(), System.currentTimeMillis())
            obj
        }
    }

    private suspend fun extractStreamsForProvider(
        config: List<ProviderConfig>,
        providerId: String,
        play: JsonObject,
        skips: List<SkipSegment>
    ): List<AnimeResolvedStream> {
        val desc = AnimeProviderCatalog.find(providerId) ?: return emptyList()
        val cfgEntry = config.firstOrNull {
            it.label.equals(providerId, true) || it.key.equals(providerId, true)
        }
        val key = when {
            cfgEntry?.isEmbed == true -> cfgEntry.parent ?: cfgEntry.key
            cfgEntry != null -> cfgEntry.key
            desc.miruroParentId != null -> config.firstOrNull { it.label.equals(desc.miruroParentId, true) }?.key ?: desc.miruroParentId
            else -> providerId
        }
        val isEmbedChild = cfgEntry?.isEmbed ?: desc.embedOnly

        val tracks = (play["tracks"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val collected = mutableListOf<AnimeResolvedStream>()

        for (trackObj in tracks) {
            val trackName = trackObj.str("track").orEmpty().lowercase()
            val audio = if (trackName == "dub") AnimeAudio.DUB else AnimeAudio.SUB
            val variant = when (trackName) {
                "ssub" -> "Soft Sub"
                "sub" -> "Hard Sub"
                "dub" -> "Dub"
                else -> continue
            }
            val providerNode = (trackObj["providers"] as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
                .firstOrNull {
                    it.str("provider").equals(key, ignoreCase = true) ||
                        it.str("provider").equals(providerId, ignoreCase = true)
                } ?: continue

            val servers = (providerNode["servers"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val defaultReferer = servers.firstNotNullOfOrNull { srv ->
                (srv["headers"] as? JsonObject)?.entries?.firstOrNull { it.key.equals("Referer", true) }
                    ?.let { (it.value as? JsonPrimitive)?.contentOrNull }
            }
            val subs = (providerNode["subtitles"] as? JsonArray).orEmpty().mapNotNull { el ->
                val sObj = el as? JsonObject ?: return@mapNotNull null
                val url = sObj.str("file") ?: sObj.str("url") ?: return@mapNotNull null
                val lang = sObj.str("language") ?: "en"
                val label = sObj.str("label") ?: lang.uppercase()
                val fmt = sObj.str("format")
                SubtitleTrackDto(
                    language = AnimeText.normalizeLang(lang),
                    label = label,
                    src = url,
                    mimeType = if (fmt.equals("vtt", true)) "text/vtt" else null,
                    headers = defaultReferer?.let { mapOf("Referer" to it) } ?: emptyMap()
                )
            }.distinctBy { it.src }

            for (srv in servers) {
                val srvName = srv.str("server").orEmpty()
                val hdrs = (srv["headers"] as? JsonObject).orEmpty()
                    .mapNotNull { (hk, hv) -> (hv as? JsonPrimitive)?.contentOrNull?.let { hk to it } }
                    .toMap()
                val rawStreams = (srv["streams"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val serverEmbed = srv.embedUrl()

                if (!isEmbedChild) {
                    var addedDirect = false
                    for (st in rawStreams) {
                        val url = st.str("url") ?: continue
                        val fmt = st.str("format").orEmpty().lowercase()
                        val kind = when {
                            fmt == "dash" || url.contains(".mpd", true) -> AnimeStreamKind.DASH
                            fmt == "mp4" || url.contains(".mp4", true) -> AnimeStreamKind.MP4
                            else -> AnimeStreamKind.HLS
                        }
                        val quality = st.str("quality") ?: srvName.ifBlank { "HD" }
                        collected += AnimeResolvedStream(
                            providerId = providerId,
                            providerLabel = desc.label,
                            url = url,
                            kind = kind,
                            audio = audio,
                            qualityLabel = quality,
                            variantLabel = variant,
                            headers = hdrs,
                            subtitles = subs,
                            skips = skips
                        )
                        addedDirect = true
                    }
                    if (!addedDirect) {
                        val embedUrls = (listOfNotNull(serverEmbed) + rawStreams.mapNotNull { it.embedUrl() }).distinct()
                        for (eu in embedUrls) {
                            collected += resolveEmbedOrFallback(desc, eu, srvName, audio, variant, hdrs, subs, skips)
                        }
                    }
                } else {
                    val embedUrls = (listOfNotNull(serverEmbed) + rawStreams.mapNotNull { it.embedUrl() }).distinct()
                    for (eu in embedUrls) {
                        collected += resolveEmbedOrFallback(desc, eu, srvName, audio, variant, hdrs, subs, skips)
                    }
                }
            }
        }
        return collected.distinctBy { "${it.url}_${it.audio}" }
    }

    private suspend fun resolveEmbedOrFallback(
        desc: com.zenflix.core.model.AnimeProviderDescriptor,
        embedUrl: String,
        serverName: String,
        audio: AnimeAudio,
        variant: String,
        headers: Map<String, String>,
        subtitles: List<SubtitleTrackDto>,
        skips: List<SkipSegment>
    ): List<AnimeResolvedStream> {
        // Natively extract VidHide / VibePlayer embeds (e.g. twin)
        val extracted = if (desc.id == "twin" || embedUrl.contains("otakuvid", true) || embedUrl.contains("bibiemb", true) || embedUrl.contains("vibeplayer", true)) {
            extractEmbedDirect(embedUrl)
        } else {
            null
        }
        if (extracted != null) {
            val combinedSubs = (subtitles + extracted.subtitles).distinctBy { it.src }
            return listOf(
                AnimeResolvedStream(
                    providerId = desc.id,
                    providerLabel = desc.label,
                    url = extracted.streamUrl,
                    kind = AnimeStreamKind.HLS,
                    audio = audio,
                    qualityLabel = serverName.ifBlank { "Native" },
                    variantLabel = variant,
                    headers = emptyMap(),
                    subtitles = combinedSubs,
                    skips = skips
                )
            )
        }
        return listOf(
            AnimeResolvedStream(
                providerId = desc.id,
                providerLabel = desc.label,
                url = embedUrl,
                kind = AnimeStreamKind.EMBED,
                audio = audio,
                qualityLabel = serverName.ifBlank { "Embed" },
                variantLabel = variant,
                headers = headers,
                subtitles = subtitles,
                skips = skips
            )
        )
    }

    private data class DirectEmbedResult(val streamUrl: String, val subtitles: List<SubtitleTrackDto>)

    private suspend fun extractEmbedDirect(embedUrl: String): DirectEmbedResult? {
        val html = runCatching {
            AnimeHttp.getText(client, embedUrl, userAgent = AnimeHttp.DESKTOP_UA)
        }.getOrNull() ?: return null

        // 1. VidHide / EarnVids (P.A.C.K.E.R. -> links = {...})
        val unpacked = if (JsPackerUnpacker.detect(html)) JsPackerUnpacker.unpackAll(html) else null
        val vidHideStream = unpacked?.let { script ->
            val literal = Regex("""\blinks\s*=\s*(\{[^{}]*\})""").find(script)?.groupValues?.get(1) ?: return@let null
            val obj = runCatching { json.parseToJsonElement(literal) as? JsonObject }.getOrNull() ?: return@let null
            obj.entries.mapNotNull { (_, v) -> (v as? JsonPrimitive)?.contentOrNull?.takeIf { it.startsWith("http", true) } }
                .maxByOrNull { u ->
                    val signed = if ('?' in u) 2 else 0
                    val m3u8 = if (u.substringBefore('?').endsWith(".m3u8", true)) 1 else 0
                    signed + m3u8
                }
        }
        // 2. VibePlayer (const src = "...m3u8")
        val streamUrl = vidHideStream
            ?: Regex("""["'](https?://[^"'\s]+\.m3u8[^"'\s]*)["']""").find(html)?.groupValues?.get(1)
            ?: return null

        val subParam = Regex("""[?&]sub=([^&]+)""").find(embedUrl)?.groupValues?.get(1)
            ?: Regex("""subtitle\s*=\s*["']([^"']+)["']""").find(html)?.groupValues?.get(1)
        val subs = if (!subParam.isNullOrBlank()) {
            val decodedUrl = if ('%' in subParam) runCatching { URLDecoder.decode(subParam, "UTF-8") }.getOrDefault(subParam) else subParam
            val langCode = Regex("""_(?:sub|dub)_([a-z]{2,3})(?:[-_.]|$)""", RegexOption.IGNORE_CASE)
                .find(decodedUrl.substringBefore('?').substringAfterLast('/'))?.groupValues?.get(1)
            listOf(
                SubtitleTrackDto(
                    language = AnimeText.normalizeLang(langCode ?: "en"),
                    label = langCode?.uppercase() ?: "Subtitles",
                    src = decodedUrl,
                    mimeType = "text/vtt"
                )
            )
        } else {
            emptyList()
        }
        return DirectEmbedResult(streamUrl, subs)
    }

    private suspend fun apiGet(path: String, query: Map<String, String> = emptyMap()): String {
        val origins = preferredOrigin?.let { p -> listOf(p) + ORIGINS.filterNot { it == p } } ?: ORIGINS
        var lastError: Throwable? = null
        for (origin in origins) {
            val url = "$origin/api/$path".toHttpUrl().newBuilder().apply {
                query.forEach { (k, v) -> addQueryParameter(k, v) }
            }.build().toString()
            val req = Request.Builder().url(url).get()
                .header("User-Agent", AnimeHttp.MOBILE_UA)
                .header("Referer", "$origin/")
                .header("Accept", "application/json, application/octet-stream;q=0.9, */*;q=0.8")
                .build()
            val res = runCatching { AnimeHttp.execute(client, req) }
                .onFailure { lastError = it }
                .getOrNull() ?: continue
            if (res.isSuccessful) {
                preferredOrigin = origin
                val ctype = res.headers["Content-Type"].orEmpty().substringBefore(';').trim()
                return if (ctype == "application/octet-stream") {
                    decodeCatalogBytes(res.body)
                } else {
                    res.text
                }
            }
            if (res.code in 400..499 && res.code != 403 && res.code != 429) {
                error("Miruro HTTP ${res.code} for $path")
            }
            lastError = IllegalStateException("Miruro HTTP ${res.code} from $origin")
        }
        throw lastError ?: IllegalStateException("All Miruro mirrors failed for $path")
    }

    internal fun decodeCatalogBytes(bytes: ByteArray): String {
        val key = CATALOG_XOR_KEY
        val unmasked = ByteArray(bytes.size) { i -> (bytes[i].toInt() xor key[i % key.size].toInt()).toByte() }
        return GZIPInputStream(ByteArrayInputStream(unmasked)).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun parseConfig(text: String): List<ProviderConfig> {
        if (text.isBlank()) return emptyList()
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return emptyList()
        val streaming = root["streaming"] as? JsonObject ?: return emptyList()
        return streaming.mapNotNull { (key, value) ->
            val o = value as? JsonObject ?: return@mapNotNull null
            ProviderConfig(
                key = key,
                label = o.str("label") ?: key,
                visible = (o["visible"] as? JsonPrimitive)?.booleanOrNull ?: true,
                parent = o.str("parent"),
                isEmbed = o.str("relationship") == "embed"
            )
        }
    }

    private fun parseSkips(arr: JsonArray?): List<SkipSegment> {
        if (arr == null) return emptyList()
        val rows = arr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val kind = o.str("kind") ?: return@mapNotNull null
            val start = o.doubleVal("start_seconds") ?: return@mapNotNull null
            val end = o.doubleVal("end_seconds") ?: return@mapNotNull null
            if (end <= start) return@mapNotNull null
            Triple(kind, start, end)
        }
        val out = mutableListOf<SkipSegment>()
        (rows.firstOrNull { it.first == "op" } ?: rows.firstOrNull { it.first == "mixed_op" })?.let {
            out += SkipSegment(kind = "intro", start = it.second, end = it.third)
        }
        (rows.firstOrNull { it.first == "ed" } ?: rows.firstOrNull { it.first == "mixed_ed" })?.let {
            out += SkipSegment(kind = "credits", start = it.second, end = it.third)
        }
        return out
    }

    private fun JsonObject.embedUrl(): String? = when (val e = this["embed"]) {
        is JsonObject -> e.str("url")
        is JsonPrimitive -> e.contentOrNull
        else -> null
    }?.takeIf { it.isNotBlank() }

    private companion object {
        val ORIGINS = listOf(
            "https://www.miruro.to",
            "https://www.miruro.tv",
            "https://www.miruro.bz",
            "https://www.miruro.ru",
            "https://www.miruro.cx"
        )
        val CATALOG_XOR_KEY = "miruro/catalog".toByteArray(Charsets.US_ASCII)
        const val CONFIG_TTL_MS = 30L * 60_000L
        const val PLAY_TTL_MS = 2L * 60_000L
    }
}
