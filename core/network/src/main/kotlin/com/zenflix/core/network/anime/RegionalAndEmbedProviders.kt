package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.di.AnimeOkHttp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class AniKotoProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "anikoto"

    private val routeCache = ConcurrentHashMap<String, Pair<List<String>, Long>>()
    private val slugCache = boundedLruMap<Int, String>(64)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val streams = resolveAudio(label, context.metadata, context.episode, audio)
            out += streams
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private suspend fun resolveAudio(
        label: String,
        meta: AnimeMetadataInfo,
        episode: Int,
        audio: AnimeAudio
    ): List<AnimeResolvedStream> {
        val primaryUrl = "$MEGAPLAY/stream/ani/${meta.anilistId}/$episode/${audio.key}"
        var result = resolveMegaPlay(primaryUrl, "https://hianimes.re/")
        if (result.hlsUrl == null && meta.malId != null) {
            val malUrl = "$MEGAPLAY/stream/mal/${meta.malId}/$episode/${audio.key}"
            val malRes = resolveMegaPlay(malUrl, "https://hianimes.re/")
            if (malRes.hlsUrl != null) result = malRes
        }
        if (result.hlsUrl == null) {
            val siteEmbed = runCatching { resolveAnikotoSiteEmbed(meta, episode, audio) }.getOrNull()
            if (siteEmbed != null) {
                val siteRes = resolveMegaPlay(siteEmbed.first, siteEmbed.second)
                if (siteRes.hlsUrl != null) result = siteRes
            }
        }

        var subOffsetMs = 0L
        if (audio == AnimeAudio.DUB && result.hlsUrl != null && result.subtitles.isNotEmpty()) {
            val streamTag = encodeTag(result.hlsUrl)
            val subTag = encodeTag(result.subtitles.first().src)
            if (streamTag != null && subTag != null && streamTag != subTag && result.embedUrl.endsWith("/dub")) {
                val subUrl = result.embedUrl.dropLast(3) + "sub"
                val subRes = runCatching { resolveMegaPlay(subUrl, "https://hianimes.re/") }.getOrNull()
                if (subRes != null && encodeTag(subRes.hlsUrl) == subTag) {
                    val dubIntro = result.skips.firstOrNull { it.kind == "intro" }?.start
                    val subIntro = subRes.skips.firstOrNull { it.kind == "intro" }?.start
                    if (dubIntro != null && subIntro != null) {
                        val delta = ((dubIntro - subIntro) * 1000.0).toLong()
                        if (abs(delta) in 1_000L..60_000L) subOffsetMs = delta
                    }
                }
            }
        }

        val list = mutableListOf<AnimeResolvedStream>()
        result.hlsUrl?.let { hls ->
            list += AnimeResolvedStream(
                providerId = id, providerLabel = label, url = hls,
                kind = AnimeStreamKind.HLS, audio = audio,
                qualityLabel = "MegaPlay", headers = mapOf("Referer" to "${result.origin}/", "Origin" to result.origin),
                subtitles = result.subtitles, skips = result.skips,
                subtitleOffsetMs = subOffsetMs
            )
        }
        if (result.embedAvailable) {
            list += AnimeResolvedStream(
                providerId = id, providerLabel = label, url = result.embedUrl,
                kind = AnimeStreamKind.EMBED, audio = audio,
                qualityLabel = "MegaPlay Embed", headers = mapOf("Referer" to "https://hianimes.re/"),
                subtitles = result.subtitles, skips = result.skips,
                subtitleOffsetMs = subOffsetMs
            )
        }
        return list
    }

    internal data class MegaPlayResolved(
        val embedUrl: String,
        val origin: String,
        val hlsUrl: String?,
        val subtitles: List<SubtitleTrackDto>,
        val skips: List<SkipSegment>,
        val embedAvailable: Boolean
    )

    internal suspend fun resolveMegaPlay(embedUrl: String, referer: String): MegaPlayResolved {
        var currentUrl = embedUrl
        var page = runCatching { AnimeHttp.getText(client, currentUrl, mapOf("Referer" to referer)) }.getOrDefault("")
        if (AnimeText.attr(page, "data-id").isBlank()) {
            val iframe = Regex("""<iframe\b[^>]*src=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(page)?.groupValues?.get(1)
            if (!iframe.isNullOrBlank()) {
                currentUrl = AnimeText.absoluteUrl(currentUrl, iframe)
                page = runCatching { AnimeHttp.getText(client, currentUrl, mapOf("Referer" to referer)) }.getOrDefault(page)
            }
        }
        val fileId = Regex("""data-id=["']([^"']+)["']""", RegexOption.IGNORE_CASE).find(page)?.groupValues?.get(1)
        val origin = AnimeText.originOf(currentUrl).ifBlank { MEGAPLAY }
        var hlsUrl: String? = null
        var metadata: JsonObject? = null

        if (!fileId.isNullOrBlank()) {
            for (route in getMegaPlayRoutes(origin, currentUrl, page)) {
                val ans = runCatching {
                    AnimeHttp.getJson(
                        client, json,
                        "$origin/$route?id=${AnimeText.urlEncode(fileId)}",
                        mapOf("Referer" to "$origin/", "X-Requested-With" to "XMLHttpRequest")
                    ) as? JsonObject
                }.getOrNull() ?: continue
                if (metadata == null) metadata = ans
                val rawFile = extractSourceFile(ans)
                if (!rawFile.isNullOrBlank()) {
                    metadata = ans
                    hlsUrl = validateManifest(rawFile, origin)
                    if (hlsUrl != null) break
                }
            }
        }

        val subs = (metadata?.get("tracks") as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val kind = o.str("kind")?.lowercase()
            if (kind != null && kind != "captions" && kind != "subtitles") return@mapNotNull null
            val rawSrc = o.str("file") ?: return@mapNotNull null
            val alignedSrc = alignSubtitleHost(rawSrc, hlsUrl)
            val lbl = o.str("label") ?: "Subtitles"
            SubtitleTrackDto(AnimeText.normalizeLang(lbl), lbl, src = alignedSrc)
        }.distinctBy { it.src }

        val skips = parseMegaPlaySkips(metadata)
        val avail = page.isNotBlank() && !page.contains("error-container", true) && !fileId.isNullOrBlank()
        return MegaPlayResolved(currentUrl, origin, hlsUrl, subs, skips, avail)
    }

    private suspend fun getMegaPlayRoutes(origin: String, embedUrl: String, pageHtml: String): List<String> {
        val now = System.currentTimeMillis()
        routeCache[origin]?.takeIf { now < it.second }?.let { return it.first }
        val scripts = Regex("""<script\b[^>]*\bsrc=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .findAll(pageHtml)
            .map { AnimeText.absoluteUrl(embedUrl, it.groupValues[1]) }
            .filter { it.startsWith("$origin/") }
            .distinct()
            .sortedByDescending { it.contains("newclient", true) }
            .take(3)
            .toList()
        val found = scripts.firstNotNullOfOrNull { sUrl ->
            runCatching { AnimeHttp.getText(client, sUrl, mapOf("Referer" to embedUrl)) }.getOrNull()?.let { js ->
                Regex("""["'](stream/getSources[\w/-]*)""", RegexOption.IGNORE_CASE).findAll(js)
                    .map { it.groupValues[1] }.distinct().sortedByDescending { it.length }.toList()
                    .takeIf { it.isNotEmpty() }
            }
        }
        val routes = ((found.orEmpty()) + "stream/getSourcesNew" + "stream/getSources").distinct()
        if (!found.isNullOrEmpty()) routeCache[origin] = routes to (now + 30 * 60_000L)
        return routes
    }

    private fun extractSourceFile(ans: JsonObject): String? {
        val sources = ans["sources"]
        val plain = when (sources) {
            is JsonObject -> sources.str("file")
            is JsonArray -> (sources.firstOrNull() as? JsonObject)?.str("file")
            else -> null
        }
        if (!plain.isNullOrBlank()) return plain
        val enc = ans.str("enc") ?: return null
        val decrypted = decryptMegaPlayEnc(enc) ?: return null
        return runCatching { (json.parseToJsonElement(decrypted) as? JsonObject)?.str("file") }.getOrNull()
    }

    private fun decryptMegaPlayEnc(enc: String): String? = runCatching {
        val cipherBytes = enc.decodeBase64()?.toByteArray()?.takeIf { it.isNotEmpty() } ?: return null
        val keyBytes = "i?LMTAx0Q6,:}50U".toByteArray(Charsets.UTF_8)
        val key32 = ByteArray(32)
        keyBytes.copyInto(key32, endIndex = minOf(32, keyBytes.size))
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), IvParameterSpec("W0;27ToaUpl_P%'c".toByteArray(Charsets.UTF_8)))
        String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
    }.getOrNull()

    private suspend fun validateManifest(masterUrl: String, origin: String): String? {
        val hdrs = mapOf("Referer" to "$origin/", "Origin" to origin)
        val masterOk = runCatching {
            AnimeHttp.getText(client, masterUrl, hdrs).trimStart().startsWith("#EXTM3U")
        }.getOrDefault(false)
        if (masterOk) return masterUrl

        val qIdx = masterUrl.indexOfFirst { it == '?' || it == '#' }.let { if (it < 0) masterUrl.length else it }
        val path = masterUrl.substring(0, qIdx)
        if (!path.endsWith("/master.m3u8")) return null
        val sibling = path.removeSuffix("master.m3u8") + "index-f1-v1-a1.m3u8" + masterUrl.substring(qIdx)
        val siblingOk = runCatching {
            AnimeHttp.getText(client, sibling, hdrs).trimStart().startsWith("#EXTM3U")
        }.getOrDefault(false)
        return if (siblingOk) sibling else null
    }

    private suspend fun resolveAnikotoSiteEmbed(meta: AnimeMetadataInfo, episode: Int, audio: AnimeAudio): Pair<String, String>? {
        val base = "https://anikototv.to"
        val slug = slugCache[meta.anilistId] ?: run {
            val titles = meta.allTitles.take(3)
            val candidates = titles.flatMap { q ->
                runCatching {
                    val obj = AnimeHttp.getJson(client, json, "$base/ajax/anime/search?keyword=${AnimeText.urlEncode(q)}", mapOf("Referer" to "$base/", "X-Requested-With" to "XMLHttpRequest")) as? JsonObject
                    val html = (obj?.get("result") as? JsonPrimitive)?.contentOrNull.orEmpty()
                    Regex("""<a\b([^>]*href=["'][^"']*/watch/[^"']+["'][^>]*)>([\s\S]*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                        .findAll(html).mapNotNull { m ->
                            val href = AnimeText.attr(m.groupValues[1], "href")
                            val s = Regex("""/watch/([^/?#"']+)""").find(href)?.groupValues?.get(1) ?: return@mapNotNull null
                            s to AnimeText.stripTags(m.groupValues[2]).ifBlank { s.replace('-', ' ') }
                        }.toList()
                }.getOrDefault(emptyList())
            }.distinctBy { it.first }
            candidates.maxByOrNull { (_, t) -> titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0 }
                ?.takeIf { (_, t) -> (titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0) >= 0.28 }
                ?.first?.also { slugCache[meta.anilistId] = it }
        } ?: return null

        val watchUrl = "$base/watch/$slug/ep-$episode"
        val watch = AnimeHttp.getText(client, watchUrl, mapOf("Referer" to "$base/"))
        val animeId = Regex("""data-anime-id=["'](\d+)["']""", RegexOption.IGNORE_CASE).find(watch)?.groupValues?.get(1) ?: return null
        val epsObj = AnimeHttp.getJson(client, json, "$base/ajax/episode/list/$animeId", mapOf("Referer" to watchUrl, "X-Requested-With" to "XMLHttpRequest")) as? JsonObject ?: return null
        val epsHtml = (epsObj["result"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val audioAttr = if (audio == AnimeAudio.DUB) "data-dub" else "data-sub"
        val epTag = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(epsHtml).map { it.value }.firstOrNull { tag ->
            val num = AnimeText.attr(tag, "data-num").toIntOrNull() ?: AnimeText.attr(tag, "data-slug").toIntOrNull()
            num == episode && AnimeText.attr(tag, audioAttr).let { it.isBlank() || it == "1" }
        } ?: return null
        val dataIds = AnimeText.attr(epTag, "data-ids").takeIf { it.isNotBlank() } ?: return null
        val srvObj = AnimeHttp.getJson(client, json, "$base/ajax/server/list?servers=${AnimeText.urlEncode(dataIds)}", mapOf("Referer" to watchUrl, "X-Requested-With" to "XMLHttpRequest")) as? JsonObject ?: return null
        val srvHtml = (srvObj["result"] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val groups = Regex("""<div\b[^>]*\bdata-type=["']([^"']+)["'][^>]*>([\s\S]*?)(?=<div\b[^>]*\bdata-type=|$)""", RegexOption.IGNORE_CASE)
            .findAll(srvHtml).map { it.groupValues[1] to it.groupValues[2] }.toList()
        val frag = if (groups.isEmpty()) srvHtml else groups.firstOrNull { it.first.trim().equals(audio.key, true) }?.second ?: return null
        val items = Regex("""<li\b[^>]*\bdata-link-id=["'][^"']+["'][^>]*>[\s\S]*?</li>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(frag).map { it.value }.toList()
        val chosen = items.firstOrNull { AnimeText.attr(it, "data-sv-id").equals("e54", true) || it.contains("Vidstream", true) }
            ?: items.firstOrNull() ?: return null
        val linkId = AnimeText.attr(chosen, "data-link-id").takeIf { it.isNotBlank() } ?: return null
        val resObj = AnimeHttp.getJson(client, json, "$base/ajax/server?get=${AnimeText.urlEncode(linkId)}", mapOf("Referer" to watchUrl, "X-Requested-With" to "XMLHttpRequest")) as? JsonObject ?: return null
        val url = ((resObj["result"] as? JsonObject) ?: resObj).str("url") ?: return null
        return url to "$base/"
    }

    private fun alignSubtitleHost(subUrl: String, streamUrl: String?): String {
        val su = runCatching { URI(subUrl) }.getOrNull() ?: return subUrl
        val st = streamUrl?.let { runCatching { URI(it) }.getOrNull() } ?: return subUrl
        if (!POOL_PATH.containsMatchIn(su.rawPath.orEmpty()) || !POOL_PATH.containsMatchIn(st.rawPath.orEmpty())) return subUrl
        if (su.rawAuthority.isNullOrBlank() || st.rawAuthority.isNullOrBlank() || su.rawAuthority == st.rawAuthority) return subUrl
        return "https://${st.rawAuthority}" + subUrl.substringAfter(su.rawAuthority)
    }

    private fun encodeTag(url: String?): String? =
        url?.let { Regex("""/([0-9a-f]{32})(?=/)""").findAll(it).map { m -> m.groupValues[1] }.toList() }?.getOrNull(1)

    private fun parseMegaPlaySkips(obj: JsonObject?): List<SkipSegment> {
        if (obj == null) return emptyList()
        val out = mutableListOf<SkipSegment>()
        (obj["intro"] as? JsonObject)?.let { i ->
            val s = i.doubleVal("start")
            val e = i.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("intro", s, e)
        }
        (obj["outro"] as? JsonObject)?.let { o ->
            val s = o.doubleVal("start")
            val e = o.doubleVal("end")
            if (s != null && e != null && e > s) out += SkipSegment("credits", s, e)
        }
        return out
    }

    private companion object {
        const val MEGAPLAY = "https://megaplay.buzz"
        val POOL_PATH = Regex("""^/anime/[0-9a-f]{32}/[0-9a-f]{32}/""", RegexOption.IGNORE_CASE)
    }
}

@Singleton
class TwoDhiveProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val aniKoto: AniKotoProvider
) : AnimeSourceProvider {
    override val id: String = "2dhive"

    private data class CapToken(val value: String, val expiresAtMs: Long)
    private val tokenShelf = ArrayDeque<CapToken>()
    private val tokenMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val malId = context.metadata.malId ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val referer = "$BASE/episode?anime=$malId&ep_num=${context.episode}"
            val html = runCatching { AnimeHttp.getText(client, referer) }.getOrDefault("")
            val props = extractAstroProps(html)
            val servers = (props?.get("servers") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .filter { ((it["dub"] as? JsonPrimitive)?.booleanOrNull ?: false) == (audio == AnimeAudio.DUB) }

            // BabaStream embeds (direct MP4 via Cap PoW on phones, embed fallback)
            val babaEmbeds = servers.mapNotNull { it.str("slug") }
                .filter { Regex("""babastream\.[^/]+/embed/""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
                .distinct()
            for (embed in babaEmbeds) {
                if (!context.isTv) {
                    val direct = runCatching { resolveBabaStream(embed, referer) }.getOrNull()
                    if (direct != null) {
                        out += AnimeResolvedStream(
                            providerId = id, providerLabel = label, url = direct.first,
                            kind = if (direct.first.contains(".m3u8", true)) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                            audio = audio, qualityLabel = "BabaStream",
                            headers = mapOf("Referer" to "${direct.second}/")
                        )
                    }
                }
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label, url = embed,
                    kind = AnimeStreamKind.EMBED, audio = audio,
                    qualityLabel = "BabaStream Embed", headers = mapOf("Referer" to referer)
                )
            }

            // HAdfree
            servers.filter { it.str("server_name").equals("HAdfree", true) }.mapNotNull { it.str("slug") }
                .take(2).forEach { slug ->
                    val streamUrl = runCatching {
                        (AnimeHttp.getJson(client, json, "$BASE/api/hadfree?slug=${AnimeText.urlEncode(slug)}", mapOf("Referer" to referer)) as? JsonObject)
                            ?.str("streamUrl")
                    }.getOrNull()
                    if (!streamUrl.isNullOrBlank()) {
                        out += AnimeResolvedStream(
                            providerId = id, providerLabel = label, url = streamUrl,
                            kind = if (streamUrl.contains(".m3u8", true)) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                            audio = audio, qualityLabel = "HAdfree",
                            headers = mapOf("Referer" to referer)
                        )
                    }
                }

            // hiAnime
            if (audio == AnimeAudio.SUB) {
                runCatching {
                    val obj = AnimeHttp.getJson(client, json, "$BASE/api/hianime?mal_id=$malId&ep_num=${context.episode}", mapOf("Referer" to referer)) as? JsonObject
                    val hls = obj?.str("m3u8") ?: return@runCatching
                    val ok = AnimeHttp.getText(client, hls, mapOf("Referer" to referer)).trimStart().startsWith("#EXTM3U")
                    if (ok) {
                        val sub = obj.str("subtitle")?.let { listOf(SubtitleTrackDto("en", "English", src = it)) }.orEmpty()
                        out += AnimeResolvedStream(
                            providerId = id, providerLabel = label, url = hls,
                            kind = AnimeStreamKind.HLS, audio = audio,
                            qualityLabel = "hiAnime", headers = mapOf("Referer" to referer), subtitles = sub
                        )
                    }
                }
            }

            // MegaPlay fallback
            val mpEmbed = "https://megaplay.buzz/stream/mal/$malId/${context.episode}/${audio.key}"
            runCatching { aniKoto.resolveMegaPlay(mpEmbed, referer) }.getOrNull()?.let { mp ->
                mp.hlsUrl?.let { hls ->
                    out += AnimeResolvedStream(
                        providerId = id, providerLabel = label, url = hls,
                        kind = AnimeStreamKind.HLS, audio = audio,
                        qualityLabel = "MegaPlay", headers = mapOf("Referer" to "${mp.origin}/", "Origin" to mp.origin),
                        subtitles = mp.subtitles, skips = mp.skips
                    )
                }
            }
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private suspend fun resolveBabaStream(embedUrl: String, referer: String): Pair<String, String>? {
        val page = AnimeHttp.getText(client, embedUrl, mapOf("Referer" to referer), AnimeHttp.DESKTOP_UA)
        val cfg = Regex("""\b(?:var|let|const)\s+\w+\s*=\s*(\{[^;]+\})\s*;""").findAll(page).firstNotNullOfOrNull { m ->
            val obj = runCatching { json.parseToJsonElement(m.groupValues[1]) as? JsonObject }.getOrNull() ?: return@firstNotNullOfOrNull null
            val sid = obj.str("sid") ?: return@firstNotNullOfOrNull null
            val pk = obj.str("pk") ?: return@firstNotNullOfOrNull null
            Triple(sid, pk, obj.str("cap"))
        } ?: return null

        val key = cfg.second.decodeBase64()?.toByteArray()?.takeIf { it.size == 16 || it.size == 24 || it.size == 32 } ?: return null
        val alg = Regex("""name\s*:\s*["'](AES-[A-Z]+)["']""").find(page)?.groupValues?.get(1)
        if (!alg.equals("AES-GCM", true)) return null
        val ivLen = Regex("""getRandomValues\(new Uint8Array\((\d+)\)\)""").find(page)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 1..16 } ?: return null
        val tagBits = Regex("""tagLength\s*:\s*(\d+)""").find(page)?.groupValues?.get(1)?.toIntOrNull() ?: 128
        val fetches = Regex("""fetch\(\s*["']([^"']+)["']""").findAll(page).map { it.groupValues[1] }.toList()
        val resolveRoute = fetches.firstOrNull { it.contains("resolve", true) } ?: return null
        val verifyRoute = fetches.firstOrNull { it.contains("verify", true) }
        val origin = AnimeText.originOf(embedUrl)

        suspend fun call(route: String, body: JsonObject): JsonObject? {
            val iv = ByteArray(ivLen).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(tagBits, iv))
            val sealed = (iv + cipher.doFinal(body.toString().toByteArray(Charsets.UTF_8))).toByteString().base64()
            val payload = buildJsonObject {
                put("s", cfg.first)
                put("d", sealed)
            }.toString()
            val ans = AnimeHttp.postJson(client, json, "$origin$route", payload, mapOf("Referer" to embedUrl), AnimeHttp.DESKTOP_UA) as? JsonObject ?: return null
            val d = ans.str("d")?.decodeBase64()?.toByteArray() ?: return null
            if (d.size <= ivLen + tagBits / 8) return null
            val dec = Cipher.getInstance("AES/GCM/NoPadding")
            dec.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(tagBits, d, 0, ivLen))
            val plain = String(dec.doFinal(d, ivLen, d.size - ivLen), Charsets.UTF_8)
            return runCatching { json.parseToJsonElement(plain) as? JsonObject }.getOrNull()
        }

        var res = call(resolveRoute, buildJsonObject { put("ts", System.currentTimeMillis()) })
        val needsVerify = res == null || (res.str("t") == "error" && res.str("m")?.contains("verify", true) == true)
        if (needsVerify && verifyRoute != null && cfg.third != null) {
            val capToken = takeCapToken(cfg.third!!) ?: return null
            val verified = call(verifyRoute, buildJsonObject {
                put("ts", System.currentTimeMillis())
                put("token", capToken)
                put("mode", "invisible")
            })
            if (verified?.str("t") != "ok") return null
            res = call(resolveRoute, buildJsonObject { put("ts", System.currentTimeMillis()) })
        }
        val u = res?.str("u") ?: return null
        return u to origin
    }

    private suspend fun takeCapToken(capBase: String): String? = tokenMutex.withLock {
        val now = System.currentTimeMillis()
        while (tokenShelf.isNotEmpty() && tokenShelf.first().expiresAtMs - 60_000L <= now) {
            tokenShelf.removeFirst()
        }
        tokenShelf.removeFirstOrNull()?.let { return@withLock it.value }
        val base = capBase.trimEnd('/')
        val ch = runCatching {
            AnimeHttp.postJson(client, json, "$base/challenge", "{}", mapOf("Referer" to capBase)) as? JsonObject
        }.getOrNull() ?: return@withLock null
        val tok = ch.str("token") ?: return@withLock null
        val counted = ch["challenge"] as? JsonObject ?: return@withLock null
        val c = counted.intVal("c") ?: return@withLock null
        val s = counted.intVal("s") ?: return@withLock null
        val d = counted.intVal("d") ?: return@withLock null
        if (c !in 1..512 || d !in 1..6) return@withLock null

        val nonces = solveCapProofs(tok, c, s, d)
        val redeemed = runCatching {
            val body = buildJsonObject {
                put("token", tok)
                put("solutions", buildJsonArray { nonces.forEach { add(JsonPrimitive(it)) } })
            }.toString()
            AnimeHttp.postJson(client, json, "$base/redeem", body, mapOf("Referer" to capBase)) as? JsonObject
        }.getOrNull() ?: return@withLock null
        if ((redeemed["success"] as? JsonPrimitive)?.booleanOrNull != true) return@withLock null
        redeemed.str("token")
    }

    private suspend fun solveCapProofs(token: String, count: Int, saltLen: Int, difficulty: Int): List<Long> =
        withContext(Dispatchers.Default) {
            val parallelism = Runtime.getRuntime().availableProcessors().coerceIn(1, 6)
            val proofs = (1..count).map { idx ->
                Triple(idx - 1, capHex("$token$idx", saltLen), capHex("$token${idx}d", difficulty))
            }
            val lanes = proofs.groupBy { it.first % parallelism }.values
            val solved = coroutineScope {
                lanes.map { lane ->
                    async {
                        val md = MessageDigest.getInstance("SHA-256")
                        lane.map { (idx, salt, target) ->
                            ensureActive()
                            idx to solveOne(salt, target, md)
                        }
                    }
                }.awaitAll()
            }
            solved.flatten().sortedBy { it.first }.map { it.second }
        }

    private fun solveOne(salt: String, target: String, md: MessageDigest): Long {
        val whole = target.length / 2
        val expected = ByteArray(whole) { target.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        val odd = target.length % 2 == 1
        val nibble = if (odd) target.last().digitToInt(16) else 0
        var counter = 0L
        while (true) {
            md.reset()
            val h = md.digest("$salt$counter".toByteArray(Charsets.UTF_8))
            var match = true
            for (i in 0 until whole) {
                if (h[i] != expected[i]) { match = false; break }
            }
            if (match && odd && ((h[whole].toInt() ushr 4) and 0xF) != nibble) match = false
            if (match) return counter
            counter++
        }
    }

    private fun capHex(value: String, length: Int): String {
        var state = 2166136261u
        for (ch in value) {
            state = state xor ch.code.toUInt()
            state += (state shl 1) + (state shl 4) + (state shl 7) + (state shl 8) + (state shl 24)
        }
        val sb = StringBuilder(length + 8)
        while (sb.length < length) {
            state = state xor (state shl 13)
            state = state xor (state shr 17)
            state = state xor (state shl 5)
            sb.append(state.toString(16).padStart(8, '0'))
        }
        return sb.substring(0, length)
    }

    private fun extractAstroProps(html: String): JsonObject? {
        val raw = Regex("""props=["'](\{[\s\S]*?\})["']""", RegexOption.IGNORE_CASE).find(html)?.groupValues?.get(1)
            ?.let(AnimeText::decodeEntities) ?: return null
        val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        return decodeAstro(root) as? JsonObject
    }

    private fun decodeAstro(el: JsonElement): JsonElement = when (el) {
        is JsonArray -> {
            if (el.size == 2 && (el[0] as? JsonPrimitive)?.intOrNull != null) {
                when ((el[0] as JsonPrimitive).intOrNull) {
                    0 -> decodeAstro(el[1])
                    1 -> JsonArray((el[1] as? JsonArray).orEmpty().map(::decodeAstro))
                    else -> decodeAstro(el[1])
                }
            } else JsonArray(el.map(::decodeAstro))
        }
        is JsonObject -> JsonObject(el.mapValues { (_, v) -> decodeAstro(v) })
        else -> el
    }

    private companion object {
        const val BASE = "https://2dhive.com"
    }
}

@Singleton
class RareAnimesProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "rareanimes"
    private val episodeMapCache = boundedLruMap<Int, Map<Int, Map<String, String>>>(48)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val epMap = getEpisodes(context.metadata)
        val langs = epMap[context.episode] ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (lang in listOf("hindi", "tamil", "telugu")) {
            val zipperUrl = langs[lang] ?: continue
            runCatching {
                val multi = AnimeHttp.getText(client, zipperUrl, mapOf("Referer" to "$BASE/"))
                val embedUrl = Regex("""<iframe\b[^>]*?\bsrc="(https?://[a-z0-9.-]+/embed/[A-Za-z0-9]+)"""", RegexOption.IGNORE_CASE)
                    .find(multi)?.groupValues?.get(1)
                    ?: Regex("""https://[a-z0-9.-]+/embed/[A-Za-z0-9]+""").find(multi)?.value
                    ?: return@runCatching
                val embedHtml = AnimeHttp.getText(client, embedUrl, mapOf("Referer" to "https://codedew.com/"))
                if (!embedHtml.contains("_juicycodes(")) return@runCatching
                val niceLang = lang.replaceFirstChar { it.uppercase() }
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = embedUrl, kind = AnimeStreamKind.EMBED,
                    audio = AnimeAudio.DUB,
                    qualityLabel = "MultiQuality ($niceLang)",
                    language = niceLang,
                    headers = mapOf("Referer" to "https://codedew.com/")
                )
            }
        }
        return out
    }

    private suspend fun getEpisodes(meta: AnimeMetadataInfo): Map<Int, Map<String, String>> {
        episodeMapCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        val queries = titles.flatMap { listOf(AnimeText.baseSeriesTitle(it), it.substringBefore(':').trim(), it) }
            .filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(4)
        val found = mutableListOf<Pair<String, String>>()
        for (q in queries) {
            val feed = runCatching {
                AnimeHttp.getText(client, "$BASE/search/${AnimeText.urlEncode(q)}/feed/rss2/", mapOf("Referer" to "$BASE/"))
            }.getOrNull() ?: continue
            if (!feed.trimStart().startsWith("<?xml")) continue
            Regex("""<item>([\s\S]*?)</item>""", RegexOption.IGNORE_CASE).findAll(feed).forEach { m ->
                val block = m.groupValues[1]
                val u = Regex("""<link>([\s\S]*?)</link>""", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.trim() ?: return@forEach
                val t = Regex("""<title>([\s\S]*?)</title>""", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)
                    ?.replace("<![CDATA[", "")?.replace("]]>", "")?.let(AnimeText::decodeEntities)?.trim() ?: return@forEach
                found += u to t
            }
        }
        val wantedSeason = AnimeText.seasonHint(titles)
        val ranked = found.distinctBy { it.first }
            .map { pair ->
                val clean = pair.second.replace(BOILERPLATE, "").trim()
                val score = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, clean) } ?: 0.0
                val sNum = AnimeText.seasonNumber(pair.second)
                val sPriority = when {
                    wantedSeason == null -> 1
                    sNum == wantedSeason -> 2
                    sNum == null -> 1
                    else -> 0
                }
                Triple(pair.first, sPriority, score)
            }
            .filter { it.third >= 0.48 }
            .sortedWith(compareByDescending<Triple<String, Int, Double>> { it.second }.thenByDescending { it.third })

        for ((postUrl, _, _) in ranked.take(4)) {
            val html = runCatching { AnimeHttp.getText(client, postUrl, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val parsed = parsePostEpisodes(html)
            if (parsed.isNotEmpty()) {
                episodeMapCache[meta.anilistId] = parsed
                return parsed
            }
            if (meta.format.equals("MOVIE", true) || meta.expectedEpisodeCount == 1) {
                val movieMap = parseMovieLinks(html)
                if (movieMap.isNotEmpty()) {
                    val single = mapOf(1 to movieMap)
                    episodeMapCache[meta.anilistId] = single
                    return single
                }
            }
        }
        return emptyMap()
    }

    private fun parsePostEpisodes(html: String): Map<Int, Map<String, String>> {
        val heads = Regex(""">\s*Episode\s+0*(\d+)""", RegexOption.IGNORE_CASE).findAll(html).toList()
        val out = LinkedHashMap<Int, Map<String, String>>()
        heads.forEachIndexed { idx, head ->
            val end = heads.getOrNull(idx + 1)?.range?.first ?: html.length
            val block = html.substring(head.range.first, end)
            val epNum = head.groupValues[1].toInt()
            val langMap = parseLangLinks(block)
            if (langMap.isNotEmpty()) out.putIfAbsent(epNum, langMap)
        }
        return out
    }

    private fun parseMovieLinks(html: String): Map<String, String> = parseLangLinks(html)

    private fun parseLangLinks(block: String): Map<String, String> {
        val labels = Regex("""\b(Hindi|Tamil|Telugu)\b""", RegexOption.IGNORE_CASE).findAll(block).toList()
        val zipRegex = Regex("""<a\b[^>]*?href="(https?://codedew\.com/zipper/\?url=[^"]+)"[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        fun pickUrl(section: String): String? {
            val links = zipRegex.findAll(section).map {
                AnimeText.decodeEntities(it.groupValues[1]) to AnimeText.stripTags(it.groupValues[2])
            }.toList()
            return (links.firstOrNull { it.second.lowercase().filter(Char::isLetter).contains("multiquality") }
                ?: links.firstOrNull { it.second.lowercase().filter(Char::isLetter).contains("multquality") }
                ?: links.firstOrNull { it.second.contains("watch", true) }
                ?: links.firstOrNull())?.first
        }
        return if (labels.isEmpty()) {
            pickUrl(block)?.let { mapOf("hindi" to it) }.orEmpty()
        } else {
            labels.mapIndexedNotNull { i, lbl ->
                val end = labels.getOrNull(i + 1)?.range?.first ?: block.length
                pickUrl(block.substring(lbl.range.first, end))?.let { lbl.value.lowercase() to it }
            }.toMap()
        }
    }

    private companion object {
        const val BASE = "https://www.rareanimes.mov"
        val BOILERPLATE = Regex("""\s*(?:[-–—:|]\s*)?\b(?:Season|Episodes?|Hindi|Tamil|Telugu|Bengali|Malayalam|Dubbed|Dual\s+Audio|Download|Watch|Complete|Uncut|Movie|Film|Series)\b.*$""", RegexOption.IGNORE_CASE)
    }
}

@Singleton
class AnimeDekhoProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "animedekho"
    private val episodeCache = boundedLruMap<Int, Map<Int, Pair<String, Int>>>(48)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val eps = getEpisodes(context.metadata)
        val (epUrl, mediaType) = eps[context.episode] ?: return emptyList()
        val page = AnimeHttp.getText(client, epUrl, mapOf("Referer" to "$BASE/"))
        val bodyTag = Regex("""<body\b[^>]*>""", RegexOption.IGNORE_CASE).find(page)?.value ?: return emptyList()
        val termId = Regex("""(?:term|postid)-(\d+)""", RegexOption.IGNORE_CASE).find(bodyTag)?.groupValues?.get(1)
            ?: return emptyList()

        val mirrors = (0..8).flatMap { idx ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/?trdekho=$idx&trid=$termId&trtype=$mediaType", mapOf("Referer" to epUrl))
                Regex("""<iframe\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
                    val src = AnimeText.attr(m.value, "src").ifBlank { AnimeText.attr(m.value, "data-src") }.trim()
                    if (src.isBlank()) null else AnimeText.absoluteUrl(BASE, src)
                }.toList()
            }.getOrDefault(emptyList())
        }.distinct().filterNot { it.contains("/aaa/down/", true) }

        val label = AnimeProviderCatalog.labelOf(id)
        return mirrors.mapIndexed { idx, url ->
            val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
            AnimeResolvedStream(
                providerId = id, providerLabel = label, url = url,
                kind = AnimeStreamKind.EMBED, audio = AnimeAudio.DUB,
                qualityLabel = host.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { "Mirror ${idx + 1}" },
                language = "Hindi", headers = mapOf("Referer" to epUrl)
            )
        }
    }

    private suspend fun getEpisodes(meta: AnimeMetadataInfo): Map<Int, Pair<String, Int>> {
        episodeCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        val queries = titles.flatMap { listOf(AnimeText.baseSeriesTitle(it), it.substringBefore(':').trim(), it) }
            .filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(3)
        val candidates = queries.firstNotNullOfOrNull { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/?s=${AnimeText.urlEncode(q)}", mapOf("Referer" to "$BASE/"))
                Regex("""<article\b[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
                    val block = m.groupValues[1]
                    val link = Regex("""<a\b[^>]*class=["'][^"']*\blnk-blk\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(block)?.value ?: return@mapNotNull null
                    val url = AnimeText.attr(link, "href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val t = Regex("""<h2\b[^>]*>([\s\S]*?)</h2>""", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.let(AnimeText::stripTags) ?: return@mapNotNull null
                    url to t
                }.toList()
            }.getOrNull()?.takeIf { it.isNotEmpty() }
        } ?: return emptyMap()

        val ranked = candidates.distinctBy { it.first }
            .map { pair -> pair.first to (titles.maxOfOrNull { t -> AnimeText.titleSelectionScore(t, pair.second) } ?: 0.0) }
            .filter { it.second >= 0.28 }.sortedByDescending { it.second }

        val hint = AnimeText.seasonHint(titles)
        for ((url, _) in ranked.take(3)) {
            val html = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val map = parseSeasonsEpisodes(html, hint, meta.expectedEpisodeCount, meta.seasonYear)
            if (map.isNotEmpty()) {
                episodeCache[meta.anilistId] = map
                return map
            }
            if ((meta.format.equals("MOVIE", true) || meta.expectedEpisodeCount == 1) && html.contains("term-") || html.contains("postid-")) {
                val single = mapOf(1 to (url to 1))
                episodeCache[meta.anilistId] = single
                return single
            }
        }
        return emptyMap()
    }

    private fun parseSeasonsEpisodes(html: String, hint: Int?, expected: Int?, year: Int?): Map<Int, Pair<String, Int>> {
        val starts = Regex("""<div\b[^>]*class=["'][^"']*\bseasons-bx\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).findAll(html).toList()
        data class SeasonBox(val num: Int?, val yr: Int?, val eps: Map<Int, Pair<String, Int>>)
        val boxes = starts.mapNotNull { st ->
            val next = starts.firstOrNull { it.range.first > st.range.first }?.range?.first ?: html.length
            val seg = html.substring(st.range.first, next)
            val lStart = Regex("""<ul\b[^>]*class=["'][^"']*\bseasons-lst\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(seg) ?: return@mapNotNull null
            val header = seg.substring(0, lStart.range.first)
            val list = seg.substring(lStart.range.last + 1)
            val sNum = Regex("""\bSeason\s*(?:<[^>]+>\s*)*(\d+)""", RegexOption.IGNORE_CASE).find(header)?.groupValues?.get(1)?.toIntOrNull()
            val sYr = Regex("""\b(?:19|20)\d{2}\b""").find(header)?.value?.toIntOrNull()
            val eps = Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE).findAll(list).mapNotNull { li ->
                val blk = li.groupValues[1]
                val u = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(blk)
                    .map { AnimeText.attr(it.value, "href") }
                    .firstOrNull { it.contains("/epi/", true) } ?: return@mapNotNull null
                val epLabel = Regex("""\bS\d+\s*[-–]\s*E(\d+)\b""", RegexOption.IGNORE_CASE).find(AnimeText.stripTags(blk))?.groupValues?.get(1)?.toIntOrNull()
                    ?: Regex("""-\d+x(\d+)(?:/|$)""", RegexOption.IGNORE_CASE).find(u)?.groupValues?.get(1)?.toIntOrNull()
                    ?: return@mapNotNull null
                epLabel to (u to 2)
            }.toMap()
            SeasonBox(sNum, sYr, eps).takeIf { eps.isNotEmpty() }
        }
        if (boxes.isEmpty()) return emptyMap()
        val picked = hint?.let { h -> boxes.firstOrNull { it.num == h } }
            ?: year?.let { y -> boxes.filter { it.yr == y }.singleOrNull() }
            ?: expected?.let { e -> boxes.filter { it.eps.size == e }.singleOrNull() }
            ?: boxes.firstOrNull { it.num == 1 } ?: boxes.first()
        return picked.eps
    }

    private companion object {
        const val BASE = "https://animedekho.app"
    }
}

@Singleton
class ToonHubProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "toonhub"
    private val catalogCache = boundedLruMap<Int, Pair<String, Map<Int, List<String>>>>(48)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val (pageUrl, epLinks) = getCatalog(context.metadata) ?: return emptyList()
        val rawLinks = epLinks[context.episode] ?: return emptyList()
        val watchLinks = rawLinks.filter { it.contains("toonstream", true) || it.contains("toon-stream", true) }
        val otherMirrors = rawLinks.filterNot { it in watchLinks || it.contains("gdmirrorbot", true) }

        val resolvedEmbeds = mutableListOf<String>()
        for (wl in watchLinks.take(2)) {
            val res = runCatching { AnimeHttp.getRaw(client, wl, mapOf("Referer" to pageUrl)) }.getOrNull() ?: continue
            if (!res.isSuccessful) continue
            val wPageUrl = res.finalUrl
            Regex("""<iframe\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(res.text).forEach { m ->
                val src = AnimeText.attr(m.value, "src").ifBlank { AnimeText.attr(m.value, "data-src") }
                if (src.isBlank()) return@forEach
                val abs = AnimeText.absoluteUrl(wPageUrl, src)
                if (!abs.contains("youtube.com", true) && !abs.contains("youtu.be", true) && abs != wPageUrl) {
                    resolvedEmbeds += abs
                }
            }
        }
        val allUrls = (resolvedEmbeds + otherMirrors).distinct()
        val label = AnimeProviderCatalog.labelOf(id)
        return allUrls.mapIndexed { idx, url ->
            val host = runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
            AnimeResolvedStream(
                providerId = id, providerLabel = label, url = url,
                kind = AnimeStreamKind.EMBED, audio = AnimeAudio.DUB,
                qualityLabel = host.substringBefore('.').replaceFirstChar { it.uppercase() }.ifBlank { "Mirror ${idx + 1}" },
                language = "Hindi", headers = mapOf("Referer" to pageUrl)
            )
        }
    }

    private suspend fun getCatalog(meta: AnimeMetadataInfo): Pair<String, Map<Int, List<String>>>? {
        catalogCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles
        val queries = titles.flatMap { listOf(AnimeText.baseSeriesTitle(it), it.substringBefore(':').trim(), it) }
            .filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(3)
        val candidates = queries.flatMap { q ->
            runCatching {
                val arr = AnimeHttp.getJson(client, json, "$BASE/wp-json/wp/v2/search?search=${AnimeText.urlEncode(q)}&per_page=20", mapOf("Referer" to "$BASE/")) as? JsonArray
                arr.orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    if (o.str("subtype")?.equals("post", true) == false) return@mapNotNull null
                    val u = o.str("url") ?: return@mapNotNull null
                    val t = o.str("title")?.let(AnimeText::decodeEntities) ?: return@mapNotNull null
                    u to t
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }

        val wantedSeason = AnimeText.seasonHint(titles) ?: 1
        val ranked = candidates.map { (u, t) ->
            var s = titles.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
            AnimeText.seasonNumber(t)?.let { cs -> s *= if (cs == wantedSeason) 1.2 else 0.45 }
            u to s.coerceAtMost(1.0)
        }.filter { it.second >= 0.28 }.sortedByDescending { it.second }

        for ((url, _) in ranked.take(4)) {
            val html = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val map = parseEpisodes(html)
            if (map.isNotEmpty()) {
                val pair = url to map
                catalogCache[meta.anilistId] = pair
                return pair
            }
        }
        return null
    }

    private fun parseEpisodes(html: String): Map<Int, List<String>> {
        val heads = Regex("""<p\b[^>]*>[\s\S]*?</p>""", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { p ->
            val num = Regex("""^Episode\s*0*(\d+)\b""", RegexOption.IGNORE_CASE).find(AnimeText.stripTags(p.value))?.groupValues?.get(1)?.toIntOrNull()
                ?: return@mapNotNull null
            Triple(p.range.first, p.range.last + 1, num)
        }.toList()
        val out = LinkedHashMap<Int, List<String>>()
        heads.forEachIndexed { idx, h ->
            val end = heads.getOrNull(idx + 1)?.first ?: html.length
            val seg = html.substring(h.second, end)
            val links = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE).findAll(seg).mapNotNull { a ->
                val raw = AnimeText.attr(a.value, "href").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                var abs = AnimeText.absoluteUrl(BASE, raw)
                if (abs.contains("/redirect/", true)) {
                    val enc = Regex("""[?&]url=([A-Za-z0-9+/=_-]+)""").find(abs)?.groupValues?.get(1)
                    val dec = enc?.replace('-', '+')?.replace('_', '/')?.let {
                        val padded = it + "=".repeat((4 - it.length % 4) % 4)
                        padded.decodeBase64()?.utf8()
                    }
                    if (!dec.isNullOrBlank() && dec.startsWith("http")) abs = dec
                }
                when {
                    abs.contains("toonstream", true) || abs.contains("toon-stream", true) ->
                        abs.replace(Regex("""(-\d+x)\d+(?=/|$)""", RegexOption.IGNORE_CASE), "$1${h.third}")
                    abs.contains("/file/", true) -> abs.replace("/file/", "/embed/", true)
                    abs.contains("/embed/", true) -> abs
                    else -> null
                }
            }.distinct().toList()
            if (links.isNotEmpty()) out[h.third] = links
        }
        return out
    }

    private companion object {
        const val BASE = "https://toonhub4u.co"
    }
}

@Singleton
class AnimekhorProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient
) : AnimeSourceProvider {
    override val id: String = "animekhor"
    private val epMapCache = boundedLruMap<Int, Map<Int, String>>(48)

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val epMap = getEpisodes(context.metadata)
        val epPageUrl = epMap[context.episode] ?: return emptyList()
        val html = AnimeHttp.getText(client, epPageUrl, mapOf("Referer" to "$BASE/"))
        val selectStart = Regex("""<div\b[^>]*class=["'][^"']*\bmobius\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(html)
        val segment = if (selectStart != null) {
            val end = html.indexOf("</select>", selectStart.range.last + 1, true).let { if (it >= 0) it else html.length }
            html.substring(selectStart.range.last + 1, end)
        } else ""

        val label = AnimeProviderCatalog.labelOf(id)
        val mirrors = Regex("""<option\b[^>]*value=["']([^"']*)["'][^>]*>([\s\S]*?)</option>""", RegexOption.IGNORE_CASE)
            .findAll(segment).mapNotNull { m ->
                val enc = m.groupValues[1].trim().takeIf { it.length >= 16 } ?: return@mapNotNull null
                val decoded = enc.decodeBase64()?.utf8() ?: return@mapNotNull null
                val src = Regex("""<iframe\b[^>]*>""", RegexOption.IGNORE_CASE).find(decoded)?.value?.let { tag ->
                    AnimeText.attr(tag, "src").ifBlank { AnimeText.attr(tag, "data-src") }
                }?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val url = AnimeText.absoluteUrl(BASE, src)
                val name = AnimeText.stripTags(m.groupValues[2]).ifBlank {
                    runCatching { URI(url).host.orEmpty().removePrefix("www.").substringBefore('.') }.getOrDefault("Mirror")
                }
                url to name
            }.distinctBy { it.first }.toList()

        return mirrors.map { (url, name) ->
            AnimeResolvedStream(
                providerId = id, providerLabel = label, url = url,
                kind = AnimeStreamKind.EMBED, audio = AnimeAudio.SUB,
                qualityLabel = name, headers = mapOf("Referer" to epPageUrl)
            )
        }
    }

    private suspend fun getEpisodes(meta: AnimeMetadataInfo): Map<Int, String> {
        epMapCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val html = AnimeHttp.getText(client, "$BASE/?s=${AnimeText.urlEncode(q)}", mapOf("Referer" to "$BASE/"))
                Regex("""<article\b[^>]*>([\s\S]*?)</article>""", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
                    val blk = m.groupValues[1]
                    val a = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE).find(blk)?.value ?: return@mapNotNull null
                    val href = AnimeText.attr(a, "href").takeIf { it.contains("/anime/") } ?: return@mapNotNull null
                    val title = AnimeText.attr(a, "title").ifBlank { return@mapNotNull null }
                    val isComic = blk.contains("typez Comic", true)
                    if (isComic) null else href to title
                }.toList()
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }
        val ranked = candidates.map { pair -> pair.first to (titles.maxOfOrNull { t -> AnimeText.titleSelectionScore(t, pair.second) } ?: 0.0) }
            .filter { it.second >= 0.28 }.sortedByDescending { it.second }.take(3)

        for ((url, _) in ranked) {
            val html = runCatching { AnimeHttp.getText(client, url, mapOf("Referer" to "$BASE/")) }.getOrNull() ?: continue
            val listStart = Regex("""<div\b[^>]*class=["'][^"']*\beplister\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE).find(html) ?: continue
            val listEnd = html.indexOf("</ul>", listStart.range.last + 1, true).let { if (it >= 0) it else html.length }
            val listHtml = html.substring(listStart.range.last + 1, listEnd)
            val eps = sortedMapOf<Int, String>()
            Regex("""<li\b[^>]*>([\s\S]*?)</li>""", RegexOption.IGNORE_CASE).findAll(listHtml).forEach { li ->
                val blk = li.groupValues[1]
                val link = Regex("""<a\b[^>]*>""", RegexOption.IGNORE_CASE).find(blk)?.value ?: return@forEach
                val epUrl = AnimeText.attr(link, "href").takeIf { it.isNotBlank() } ?: return@forEach
                val epLabel = Regex("""<div\b[^>]*class=["'][^"']*\bepl-num\b[^"']*["'][^>]*>([\s\S]*?)</div>""", RegexOption.IGNORE_CASE)
                    .find(blk)?.groupValues?.get(1)?.let(AnimeText::stripTags) ?: return@forEach
                val body = epLabel.trim().replace(Regex("""^S\d+\s*""", RegexOption.IGNORE_CASE), "")
                val nums = Regex("""\d+""").findAll(body).mapNotNull { it.value.toIntOrNull() }.toList()
                val range = when {
                    nums.isEmpty() -> emptyList()
                    nums.size == 1 -> listOf(nums.first())
                    nums.last() in nums.first()..(nums.first() + 26) -> (nums.first()..nums.last()).toList()
                    else -> listOf(nums.first())
                }
                range.forEach { eps.putIfAbsent(it, epUrl) }
            }
            if (eps.isNotEmpty()) {
                epMapCache[meta.anilistId] = eps
                return eps
            }
        }
        return emptyMap()
    }

    private companion object {
        const val BASE = "https://animekhor.org"
    }
}

@Singleton
class KartoonsProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "kartoons"
    private val epMapCache = boundedLruMap<Int, Map<Int, String>>(32)
    @Volatile private var preferredBase = "https://api.kartoons.to/api"

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val tokens = context.kartoonsToken.split(',', '\n', '\r')
            .map(String::trim).filter(String::isNotBlank).distinct()
        if (tokens.isEmpty()) return emptyList()

        val epId = resolveEpisodeId(context.metadata, context.episode) ?: return emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        for (tok in tokens.take(3)) {
            val res = runCatching {
                val r = AnimeHttp.getRaw(client, "$preferredBase/cloudstream/episode/$epId/links?token=${AnimeText.urlEncode(tok)}", mapOf("Accept" to "application/json"), "okhttp/4.12")
                if (!r.isSuccessful) return@runCatching null
                val root = json.parseToJsonElement(r.text) as? JsonObject ?: return@runCatching null
                ((root["data"] as? JsonObject)?.get("links") as? JsonArray).orEmpty().mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val u = o.str("url") ?: return@mapNotNull null
                    val n = o.str("name") ?: "Odelu"
                    n to u
                }
            }.getOrNull()
            if (!res.isNullOrEmpty()) {
                return res.map { (name, url) ->
                    AnimeResolvedStream(
                        providerId = id, providerLabel = label, url = url,
                        kind = AnimeStreamKind.HLS, audio = AnimeAudio.DUB,
                        qualityLabel = name, language = "Hindi"
                    )
                }
            }
        }
        return emptyList()
    }

    private suspend fun resolveEpisodeId(meta: AnimeMetadataInfo, episode: Int): String? {
        val cached = epMapCache[meta.anilistId]
        if (cached != null) return cached[episode]
        if (meta.format.equals("MOVIE", true)) return null

        val titles = meta.allTitles
        val queries = titles.flatMap { listOf(AnimeText.baseSeriesTitle(it), it.substringBefore(':').trim(), it) }
            .map { Normalizer.normalize(it, Normalizer.Form.NFD).filterNot { c -> Character.getType(c) == Character.NON_SPACING_MARK.toInt() } }
            .filter { it.length >= 3 }.distinctBy { it.lowercase() }.take(3)

        val candidates = queries.flatMap { q ->
            runCatching {
                val text = getApi("/shows?search=${AnimeText.urlEncode(q)}&limit=20")
                val arr = (json.parseToJsonElement(text) as? JsonObject)?.get("data") as? JsonArray ?: return@runCatching emptyList()
                arr.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val sid = o.str("_id") ?: return@mapNotNull null
                    val cat = o.str("category")
                    if (cat != null && !cat.equals("Anime", true)) return@mapNotNull null
                    sid to o.str("title").orEmpty()
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }

        val bestShow = candidates.map { (sid, t) ->
            val cleaned = t.replace(Regex("""\s+[-–—|]\s+.*\b(?:hindi|dub|fan\s*edit)\b.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s*[(\[][^()\[\]]{1,24}[)\]]\s*"""), " ").trim()
            val score = titles.flatMap { listOf(it, AnimeText.baseSeriesTitle(it)) }
                .maxOfOrNull { AnimeText.titleSelectionScore(it, cleaned) } ?: 0.0
            sid to score
        }.filter { it.second >= 0.45 }.maxByOrNull { it.second }?.first ?: return null

        val showObj = (json.parseToJsonElement(getApi("/shows/$bestShow")) as? JsonObject)?.get("data") as? JsonObject ?: return null
        val seasons = (showObj["seasons"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val sid = o.str("_id") ?: return@mapNotNull null
            val sNum = o.intVal("seasonNumber") ?: 0
            val count = o.intVal("episodeCount") ?: 0
            val yr = o.intVal("releaseYear")
            if (sNum > 0 && count > 0) Triple(sid, sNum, count to yr) else null
        }.sortedBy { it.second }
        if (seasons.isEmpty()) return null

        val hint = AnimeText.seasonHint(titles.map { it.replace(Regex("""[\s:-]*\b(?:part|cour)\s*\d+\s*$""", RegexOption.IGNORE_CASE), "") })
        val picked = hint?.let { h -> seasons.firstOrNull { it.second == h } }
            ?: meta.seasonYear?.let { y -> seasons.firstOrNull { it.third.second == y } }
            ?: seasons.first()

        val epsBody = getApi("/shows/$bestShow/season/${picked.first}/all-episodes")
        val epsArr = (json.parseToJsonElement(epsBody) as? JsonObject)?.get("data") as? JsonArray ?: return null
        val rawMap = epsArr.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val eid = o.str("_id") ?: return@mapNotNull null
            val num = o.intVal("episodeNumber")?.takeIf { it > 0 } ?: return@mapNotNull null
            num to eid
        }.toMap()

        val before = seasons.filter { it.second < picked.second }.sumOf { it.third.first }
        val offset = if (before > 0 && rawMap.keys.any { it > before }) before else 0
        val normalized = if (offset > 0) rawMap.entries.filter { it.key > offset }.associate { (it.key - offset) to it.value } else rawMap
        if (normalized.isNotEmpty()) epMapCache[meta.anilistId] = normalized
        return normalized[episode]
    }

    private suspend fun getApi(path: String): String {
        val bases = listOf(preferredBase, "https://api.kartoons.me/api").distinct()
        for (b in bases) {
            val res = runCatching { AnimeHttp.getRaw(client, "$b$path", mapOf("Accept" to "application/json"), "okhttp/4.12") }.getOrNull()
            if (res != null && res.isSuccessful) {
                preferredBase = b
                return res.text
            }
        }
        error("Kartoons API failed for $path")
    }
}

@Singleton
class RiftProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) : AnimeSourceProvider {
    override val id: String = "rift"

    private data class RiftSession(val fid: String, val gateway: String, val deviceId: String, val buildId: String)
    @Volatile private var session: RiftSession? = null
    private val sessionMutex = Mutex()
    private val titleIdCache = ConcurrentHashMap<Int, String>()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val sess = ensureSession(context.riftFirebaseApiKey)
        val titleId = resolveTitleId(sess, context.metadata) ?: return emptyList()
        val epsObj = api(sess, "/library/episodes/$titleId?sort_by_latest=1&with_arcs=true&with_favorites=true") ?: return emptyList()
        val epRow = (epsObj["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            .firstOrNull { it.intVal("episode_number") == context.episode } ?: return emptyList()
        val epId = epRow.str("_id") ?: return emptyList()

        val skips = buildList {
            (epRow["intro"] as? JsonObject)?.let { i ->
                val s = i.doubleVal("start")
                val e = i.doubleVal("end")
                if (s != null && e != null && e > s) add(SkipSegment("intro", s, e))
            }
            (epRow["outro"] as? JsonObject)?.let { o ->
                val s = o.doubleVal("start")
                val e = o.doubleVal("end")
                if (s != null && e != null && e > s) add(SkipSegment("credits", s, e))
            }
        }

        val srcResp = api(sess, "/library/episode/sources", buildJsonObject {
            put("animeId", titleId)
            put("episodeId", epId)
            put("episode_number", context.episode)
        }) ?: return emptyList()

        val items = (srcResp["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for ((tag, audio) in listOf("ar_sub" to AnimeAudio.SUB, "ar_dub" to AnimeAudio.DUB)) {
            val hosts = items.filter {
                val st = it.str("sub_title").orEmpty()
                st.startsWith(tag) || (tag == "ar_sub" && st.isBlank())
            }.filterNot { it.str("provider") == "streamtape" }.take(3)

            for (h in hosts) {
                val hostId = h.str("_id") ?: continue
                val canPlay = api(sess, "/library/episode/source/can_play", buildJsonObject {
                    put("episodeId", epId)
                    put("hostId", hostId)
                    put("is_download", false)
                    put("event_name", "play_episode_unlocked")
                })
                val sid = canPlay?.str("sessionId") ?: continue
                val qualities = (h["qualities"] as? JsonArray).orEmpty()
                    .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.ifEmpty { listOf("720P") }
                for (q in qualities.take(2)) {
                    val linkObj = api(sess, "/library/episode/source/direct_link", buildJsonObject {
                        put("id", hostId)
                        put("quality", q)
                        put("with_internal_player", "1")
                        put("sessionId", sid)
                    }) ?: continue
                    val videoUrl = if ((linkObj["url_response"] as? JsonPrimitive)?.booleanOrNull == true) {
                        linkObj.str("videoUrl")
                    } else null
                    if (videoUrl.isNullOrBlank()) continue
                    val hdrs = (linkObj["http_headers"] as? JsonObject)?.entries
                        ?.mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }
                        ?.toMap().orEmpty()
                    val tracks = (linkObj["tracks"] as? JsonArray).orEmpty().mapNotNull { tr ->
                        val tObj = tr as? JsonObject ?: return@mapNotNull null
                        val u = tObj.str("file") ?: tObj.str("url") ?: return@mapNotNull null
                        val lbl = tObj.str("label") ?: tObj.str("language") ?: "Arabic"
                        SubtitleTrackDto(AnimeText.normalizeLang(lbl), lbl, src = u)
                    }
                    out += AnimeResolvedStream(
                        providerId = id, providerLabel = label, url = videoUrl,
                        kind = if (videoUrl.contains(".m3u8")) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                        audio = audio, qualityLabel = q.lowercase(), language = "Arabic",
                        headers = hdrs, subtitles = tracks, skips = skips
                    )
                }
                if (out.any { it.audio == audio }) break
            }
        }
        return out
    }

    private suspend fun resolveTitleId(sess: RiftSession, meta: AnimeMetadataInfo): String? {
        titleIdCache[meta.anilistId]?.let { return it }
        val queries = listOfNotNull(meta.romajiTitle, meta.englishTitle, meta.nativeTitle)
            .map(String::trim).filter(String::isNotBlank).distinct().take(2)
        for (q in queries) {
            val res = api(sess, "/library/search?page=0&sort_by=release_year&sort_direction=1&text_direction=jp", buildJsonObject {
                put("query", q)
            }) ?: continue
            val items = (res["items"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
            val byAl = items.firstOrNull { item ->
                val pic = item.str("medium_picture") ?: item.str("large_picture").orEmpty()
                val al = Regex("""anilistcdn/media/anime/(?:cover|banner)/[^/]+/(?:bx|b|nx|n)?(\d+)""").find(pic)?.groupValues?.get(1)?.toIntOrNull()
                al == meta.anilistId
            }?.str("_id")
            if (byAl != null) {
                titleIdCache[meta.anilistId] = byAl
                return byAl
            }
            val best = items.maxByOrNull { item ->
                val t = item.str("title").orEmpty()
                val alt = item.str("alternative_title").orEmpty()
                queries.maxOfOrNull { maxOf(AnimeText.titleSelectionScore(it, t), AnimeText.titleSelectionScore(it, alt)) } ?: 0.0
            }
            val bestScore = best?.let { item ->
                val t = item.str("title").orEmpty()
                queries.maxOfOrNull { AnimeText.titleSelectionScore(it, t) } ?: 0.0
            } ?: 0.0
            if (best != null && bestScore >= 0.55) {
                val chosen = best.str("_id")
                if (chosen != null) {
                    titleIdCache[meta.anilistId] = chosen
                    return chosen
                }
            }
        }
        return null
    }

    private suspend fun ensureSession(firebaseApiKey: String): RiftSession = sessionMutex.withLock {
        session?.let { return@withLock it }
        val buildId = "AP2A.240805.015"
        var fid = syntheticFid()
        var gateway = GATEWAY_FALLBACK

        if (firebaseApiKey.isNotBlank()) {
            runCatching {
                val installRes = AnimeHttp.postJson(
                    client, json,
                    "https://firebaseinstallations.googleapis.com/v1/projects/anime-rift-4142e/installations",
                    buildJsonObject {
                        put("fid", "")
                        put("appId", FIREBASE_APP_ID)
                        put("authVersion", "FIS_v2")
                        put("sdkVersion", "a:19.1.0")
                    }.toString(),
                    mapOf("X-Android-Package" to ANDROID_PKG, "X-Android-Cert" to ANDROID_CERT, "x-goog-api-key" to firebaseApiKey)
                ) as? JsonObject
                val rFid = installRes?.str("fid")
                val tok = (installRes?.get("authToken") as? JsonObject)?.str("token")
                if (!rFid.isNullOrBlank() && !tok.isNullOrBlank()) {
                    fid = rFid
                    val rcRes = AnimeHttp.postJson(
                        client, json,
                        "https://firebaseremoteconfig.googleapis.com/v1/projects/536921039715/namespaces/firebase:fetch",
                        buildJsonObject {
                            put("appVersion", "99.0.0")
                            put("appInstanceIdToken", tok)
                            put("appBuild", "68")
                            put("appInstanceId", fid)
                            put("appId", FIREBASE_APP_ID)
                            put("platformVersion", "34")
                            put("sdkVersion", "23.0.1")
                            put("packageName", ANDROID_PKG)
                        }.toString(),
                        mapOf("X-Goog-Api-Key" to firebaseApiKey, "X-Android-Package" to ANDROID_PKG, "X-Android-Cert" to ANDROID_CERT, "X-Goog-Firebase-Installations-Auth" to tok)
                    ) as? JsonObject
                    (rcRes?.get("entries") as? JsonObject)?.str("anime_rift_android_gateway_base_url_v4")
                        ?.replace("\"", "")?.trim()?.takeIf { it.startsWith("http") }?.let { gateway = it }
                }
            }
        }

        val deviceId = "$fid:APA91b${UUID.randomUUID().toString().replace("-", "")}"
        val s = RiftSession(fid, gateway, deviceId, buildId)
        runCatching {
            api(s, "/auth/register/device", buildJsonObject {
                put("deviceId", deviceId)
                put("current_app_version", "99.0.0")
                put("device_os", "android")
                put("device_environment", "production")
                put("device_info", """{"model":"Pixel 8 Pro","brand":"google","androidVersion":"14","sdkInt":34,"buildId":"$buildId"}""")
                put("install_source", "IS_INSTALLED_FROM_PLAY_PACKAGE_INSTALLER")
                put("deviceOsId", buildId)
                put("firebaseInstallationId", fid)
                put("apn_token", JsonNull)
                put("install_mode", 2)
            })
        }
        session = s
        s
    }

    private suspend fun api(sess: RiftSession, path: String, body: JsonObject? = null): JsonObject? {
        val url = if (path.startsWith("http")) path else "${sess.gateway}$path"
        val ts = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()) + ".000000"
        val hdrs = mapOf(
            "x-device-os-id" to sess.buildId,
            "x-device-release-version" to "99.0.0",
            "x-firebase-app-check" to "null",
            "authorization" to "Bearer null",
            "x-installation-source" to "IS_INSTALLED_FROM_PLAY_PACKAGE_INSTALLER",
            "accept" to "application/json",
            "x-firebase-id" to sess.fid,
            "x-device-id" to sess.deviceId,
            "x-device-timezone" to ts,
            "x-device-language" to "ar",
            "x-platform" to "Mobile",
            "x-os" to "android"
        )
        val res = if (body == null) {
            AnimeHttp.getRaw(client, url, hdrs, "Dart/3.10 (dart:io)")
        } else {
            AnimeHttp.postText(client, url, body.toString().toRequestBody(AnimeHttp.JSON_MEDIA_TYPE), hdrs, "Dart/3.10 (dart:io)")
        }
        if (!res.isSuccessful) return null
        val obj = runCatching { json.parseToJsonElement(res.text) as? JsonObject }.getOrNull() ?: return null
        if (obj.str("errorCode") != null) return null
        return obj
    }

    private fun syntheticFid(): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        val rng = SecureRandom()
        return buildString(22) { repeat(22) { append(chars[rng.nextInt(chars.length)]) } }
    }

    private companion object {
        const val GATEWAY_FALLBACK = "https://gateway.embrassme.top/api/v4"
        const val FIREBASE_APP_ID = "1:536921039715:android:78825c96b74de921b8e956"
        const val ANDROID_PKG = "com.riftapps.animerift"
        const val ANDROID_CERT = "AF40CE82A52AA4107F311D8B9727D01C8D02250B"
    }
}
