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
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AllAnimeExternalExtractor @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) {
    fun supports(url: String): Boolean {
        val u = url.lowercase()
        return GOGO_MARKERS.any(u::contains) || "dood" in u || "ok.ru" in u || "okru" in u ||
            "mp4upload.com" in u || "streamlare.com" in u
    }

    suspend fun resolve(url: String, sourceName: String, audio: AnimeAudio): List<AnimeResolvedStream> =
        runCatching {
            val u = url.lowercase()
            when {
                GOGO_MARKERS.any(u::contains) -> resolveGogo(url, sourceName, audio)
                "dood" in u -> listOfNotNull(resolveDood(url, sourceName, audio))
                "ok.ru" in u || "okru" in u -> resolveOkru(url, sourceName, audio)
                "mp4upload.com" in u -> resolveMp4Upload(url, sourceName, audio)
                "streamlare.com" in u -> resolveStreamlare(url, sourceName, audio)
                else -> emptyList()
            }
        }.getOrDefault(emptyList())

    private suspend fun resolveGogo(url: String, sourceName: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        val html = AnimeHttp.getText(client, url)
        val iv = classValue(html, "wrapper").substringAfter("container-", "").takeWhile(Char::isDigit).toByteArray()
        val secret = classValue(html, "body").substringAfter("container-", "").takeWhile(Char::isDigit).toByteArray()
        val decKey = classValue(html, "videocontent").substringAfter("videocontent-", "").takeWhile(Char::isDigit).toByteArray()
        if (iv.isEmpty() || secret.isEmpty() || decKey.isEmpty()) return emptyList()

        val tag = Regex("""<script\b[^>]*\bdata-value\s*=\s*(["']).*?\1[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.value ?: return emptyList()
        val encParams = AnimeText.attr(tag, "data-value")
        val ajaxParams = aesCbc(encParams, iv, secret, false).substringAfter('&')
        val parsed = url.toHttpUrl()
        val id = parsed.queryParameter("id") ?: return emptyList()
        val encId = aesCbc(id, iv, secret, true)
        val host = "${parsed.scheme}://${parsed.host}"
        val resp = AnimeHttp.getText(client, "$host/encrypt-ajax.php?id=$encId&$ajaxParams&alias=$id", mapOf("X-Requested-With" to "XMLHttpRequest"))
        val encData = (json.parseToJsonElement(resp) as? JsonObject)?.str("data") ?: return emptyList()
        val decJson = json.parseToJsonElement(aesCbc(encData, iv, decKey, false)) as? JsonObject ?: return emptyList()

        return (decJson["source"] as? JsonArray).orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val sUrl = o.str("file") ?: return@mapNotNull null
            val kind = when {
                o.str("type").equals("hls", true) || sUrl.contains(".m3u8", true) -> AnimeStreamKind.HLS
                sUrl.contains(".mpd", true) -> AnimeStreamKind.DASH
                else -> AnimeStreamKind.MP4
            }
            AnimeResolvedStream(
                providerId = "allanime",
                providerLabel = AnimeProviderCatalog.labelOf("allanime"),
                url = sUrl,
                kind = kind,
                audio = audio,
                qualityLabel = o.str("label") ?: sourceName,
                headers = mapOf("Referer" to url)
            )
        }
    }

    private suspend fun resolveDood(url: String, sourceName: String, audio: AnimeAudio): AnimeResolvedStream? {
        val page = AnimeHttp.getRaw(client, url)
        if (!page.isSuccessful) return null
        val path = Regex("""/pass_md5/[^'"\s<]+""").find(page.text)?.value ?: return null
        val base = AnimeText.originOf(page.finalUrl)
        val passUrl = AnimeText.absoluteUrl(base, path)
        val tok = passUrl.substringAfterLast('/')
        val prefix = AnimeHttp.getText(client, passUrl, mapOf("Referer" to page.finalUrl)).trim()
        if (!prefix.startsWith("http")) return null
        val rnd = (1..10).map { "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"[SecureRandom().nextInt(62)] }.joinToString("")
        return AnimeResolvedStream(
            providerId = "allanime",
            providerLabel = AnimeProviderCatalog.labelOf("allanime"),
            url = "$prefix$rnd?token=$tok&expiry=${System.currentTimeMillis()}",
            kind = AnimeStreamKind.MP4,
            audio = audio,
            qualityLabel = "Dood $sourceName",
            headers = mapOf("Referer" to "$base/")
        )
    }

    private suspend fun resolveOkru(url: String, sourceName: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        val html = AnimeHttp.getText(client, url)
        val tag = Regex("""<div\b[^>]*\bdata-options\s*=\s*(["']).*?\1[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.value ?: return emptyList()
        val opts = AnimeText.attr(tag, "data-options").replace("\\u0026", "&").replace("\\/", "/")
        val label = AnimeProviderCatalog.labelOf("allanime")
        Regex("""\\?"ondemandHls\\?"\s*:\s*\\?"([^"]+)\\?"""").find(opts)?.groupValues?.get(1)?.let { hls ->
            return listOf(AnimeResolvedStream("allanime", label, hls, AnimeStreamKind.HLS, audio, "Ok.ru $sourceName", headers = mapOf("Referer" to url)))
        }
        return Regex("""\\?"name\\?"\s*:\s*\\?"([^"]+)\\?"[\s\S]*?\\?"url\\?"\s*:\s*\\?"([^"]+)\\?"""").findAll(opts).mapNotNull { m ->
            val u = m.groupValues[2].replace("\\u0026", "&").replace("\\/", "/")
            if (!u.startsWith("http")) return@mapNotNull null
            AnimeResolvedStream("allanime", label, u, if (u.contains(".m3u8")) AnimeStreamKind.HLS else AnimeStreamKind.MP4, audio, "Ok.ru ${m.groupValues[1]}", headers = mapOf("Referer" to url))
        }.distinctBy { it.url }.toList()
    }

    private suspend fun resolveMp4Upload(url: String, sourceName: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        val ref = "https://mp4upload.com/"
        val html = AnimeHttp.getText(client, url, mapOf("Referer" to ref))
        val script = Regex("""<script\b[^>]*>([\s\S]*?)</script>""", RegexOption.IGNORE_CASE).findAll(html).map { it.groupValues[1] }
            .firstNotNullOfOrNull { cand ->
                when {
                    JsPackerUnpacker.detect(cand) -> JsPackerUnpacker.unpackAll(cand)
                    "player.src" in cand || ".src(" in cand -> cand
                    else -> null
                }
            } ?: return emptyList()
        val videoUrl = listOf(
            Regex("""\.src\(\s*\{?[\s\S]*?src\s*:\s*["']([^"']+)"""),
            Regex("""\.src\(\s*["']([^"']+)"""),
            Regex("""\bfile\s*:\s*["']([^"']+)""")
        ).firstNotNullOfOrNull { it.find(script)?.groupValues?.get(1) }?.replace("\\/", "/") ?: return emptyList()
        return listOf(
            AnimeResolvedStream(
                providerId = "allanime",
                providerLabel = AnimeProviderCatalog.labelOf("allanime"),
                url = videoUrl,
                kind = if (videoUrl.contains(".m3u8")) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                audio = audio,
                qualityLabel = "MP4Upload $sourceName",
                headers = mapOf("Referer" to ref)
            )
        )
    }

    private suspend fun resolveStreamlare(url: String, sourceName: String, audio: AnimeAudio): List<AnimeResolvedStream> {
        val vid = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
        if (vid.isBlank()) return emptyList()
        val root = AnimeHttp.postJson(client, json, "https://slwatch.co/api/video/stream/get", """{"id":"$vid"}""") as? JsonObject ?: return emptyList()
        val file = root.str("file")?.replace("\\/", "/") ?: return emptyList()
        if (!file.startsWith("http")) return emptyList()
        return listOf(
            AnimeResolvedStream(
                providerId = "allanime",
                providerLabel = AnimeProviderCatalog.labelOf("allanime"),
                url = file,
                kind = if (file.contains(".m3u8", true)) AnimeStreamKind.HLS else AnimeStreamKind.MP4,
                audio = audio,
                qualityLabel = "Streamlare $sourceName",
                headers = mapOf("Referer" to url)
            )
        )
    }

    private fun classValue(html: String, cls: String): String =
        Regex("""<(?:body|div)\b[^>]*\bclass\s*=\s*(["'])(.*?)\1[^>]*>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
            .findAll(html).firstOrNull { m ->
                (cls == "body" && m.value.startsWith("<body", true)) || m.groupValues[2].split(Regex("\\s+")).any { it.equals(cls, true) }
            }?.groupValues?.get(2).orEmpty()

    private fun aesCbc(value: String, iv: ByteArray, key: ByteArray, encrypt: Boolean): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return if (encrypt) {
            cipher.doFinal(value.toByteArray()).toByteString().base64()
        } else {
            String(cipher.doFinal(value.decodeBase64()?.toByteArray() ?: ByteArray(0)))
        }
    }

    private companion object {
        val GOGO_MARKERS = listOf("gogo", "goload", "gogohd", "playgo", "s3taku", "alions", "awish", "embtaku", "anicdn")
    }
}

@Singleton
class AllAnimeProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val externalExtractor: AllAnimeExternalExtractor
) : AnimeSourceProvider {
    override val id: String = "allanime"

    private data class CryptoScheme(
        val saltMul: Int = 17,
        val saltAdd: Int = 31,
        val fragMul: Int = 41,
        val fragAdd: Int = 7,
        val bootPrefix: String = "aa-boot:",
        val join: String = ":",
        val parts: List<String> = listOf("buildId", "group", "host", "epoch", "lane"),
        val omitEmptyLane: Boolean = false
    )

    private data class Material(val key: ByteArray, val epoch: Long, val buildId: String, val expiresAt: Long)

    @Volatile private var cachedMaterial: Material? = null
    private val showIdCache = ConcurrentHashMap<Int, String>()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val showId = resolveShowId(context.metadata) ?: return emptyList()
        val out = mutableListOf<AnimeResolvedStream>()
        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val payload = runCatching { fetchSourcesCurrent(showId, audio, context.episode) }.getOrNull()
                ?: runCatching { fetchSourcesLegacy(showId, audio, context.episode) }.getOrNull()
                ?: continue
            out += decodeSources(payload, audio)
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private suspend fun decodeSources(decoded: JsonElement, audio: AnimeAudio): List<AnimeResolvedStream> {
        val root = decoded as? JsonObject ?: return emptyList()
        val sourceUrls = ((root["episode"] as? JsonObject)?.get("sourceUrls") as? JsonArray)
            ?: (root["sourceUrls"] as? JsonArray) ?: return emptyList()
        val subs = parseSubtitles(decoded)
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        val sorted = sourceUrls.mapNotNull { it as? JsonObject }
            .sortedByDescending { (it["priority"] as? JsonPrimitive)?.doubleOrNull ?: 0.0 }

        for (item in sorted) {
            val name = item.str("sourceName").orEmpty()
            if (name.equals("Ss-Hls", true)) continue
            val rawUrl = item.str("sourceUrl") ?: continue
            val url = decodeXorSourceUrl(rawUrl)

            if (rawUrl.startsWith("--") || rawUrl.startsWith("#") || rawUrl.startsWith("-#")) {
                if (url.contains("/clock") || url.startsWith("/apivtwo/")) {
                    val clockRes = resolveClock(url, audio, name)
                    out += clockRes.first.map { it.copy(subtitles = (it.subtitles + clockRes.second + subs).distinctBy { s -> s.src }) }
                }
                continue
            }
            if (!url.startsWith("http")) continue
            if (externalExtractor.supports(url)) {
                val extracted = externalExtractor.resolve(url, name, audio)
                if (extracted.isNotEmpty()) {
                    out += extracted.map { it.copy(subtitles = subs) }
                } else {
                    out += AnimeResolvedStream(id, label, url, AnimeStreamKind.EMBED, audio, "$name Embed", headers = mapOf("Referer" to PLAYER_REFERER), subtitles = subs)
                }
                continue
            }
            val isDirect = url.contains(".m3u8", true) || url.contains(".mp4", true) ||
                (item.str("type").equals("player", true) && !url.contains("player", true))
            val kind = when {
                !isDirect -> AnimeStreamKind.EMBED
                url.contains(".m3u8", true) -> AnimeStreamKind.HLS
                else -> AnimeStreamKind.MP4
            }
            out += AnimeResolvedStream(id, label, url, kind, audio, name.ifBlank { "Stream" }, headers = mapOf("Referer" to PLAYER_REFERER), subtitles = subs)
        }
        return out
    }

    private suspend fun resolveClock(path: String, audio: AnimeAudio, fallbackName: String): Pair<List<AnimeResolvedStream>, List<SubtitleTrackDto>> {
        val origin = PLAYER_REFERER.removeSuffix("/")
        val url = AnimeText.absoluteUrl(origin, path)
        val root = runCatching { AnimeHttp.getJson(client, json, url, mapOf("Referer" to PLAYER_REFERER)) as? JsonObject }.getOrNull()
            ?: return emptyList<AnimeResolvedStream>() to emptyList()
        val label = AnimeProviderCatalog.labelOf(id)
        val streams = (root["links"] as? JsonArray).orEmpty().flatMap { el ->
            val l = el as? JsonObject ?: return@flatMap emptyList()
            val su = l.str("link") ?: l.str("url") ?: return@flatMap emptyList()
            val kind = when {
                l.str("hls") == "true" || su.contains(".m3u8", true) || su.contains("repackager.wixmp", true) -> AnimeStreamKind.HLS
                su.contains(".mpd", true) -> AnimeStreamKind.DASH
                else -> AnimeStreamKind.MP4
            }
            listOf(AnimeResolvedStream(id, label, su, kind, audio, l.str("resolutionStr") ?: fallbackName, headers = mapOf("Referer" to PLAYER_REFERER)))
        }
        return streams to parseSubtitles(root)
    }

    private suspend fun resolveShowId(meta: AnimeMetadataInfo): String? {
        showIdCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        val candidates = titles.flatMap { q ->
            runCatching {
                val vars = buildJsonObject {
                    putJsonObject("search") { put("allowAdult", meta.isAdult); put("allowUnknown", false); put("query", q) }
                    put("limit", 20); put("page", 1); put("translationType", "sub"); put("countryOrigin", "ALL")
                }
                val body = buildJsonObject { put("query", SEARCH_GQL); put("variables", vars) }.toString()
                val hdrs = mapOf("Referer" to API_REFERER, "Origin" to API_ORIGIN)
                val root = runCatching {
                    AnimeHttp.postJson(client, json, "$CURRENT_ORIGIN/api", body, hdrs) as? JsonObject
                }.getOrNull() ?: (AnimeHttp.postJson(client, json, LEGACY_API, body, hdrs) as? JsonObject)
                val edges = (((root?.get("data") as? JsonObject)?.get("shows") as? JsonObject)?.get("edges") as? JsonArray).orEmpty()
                edges.mapNotNull { el ->
                    val o = el as? JsonObject ?: return@mapNotNull null
                    val sid = o.str("_id") ?: return@mapNotNull null
                    Triple(sid, o.str("name") ?: sid, o.intVal("malId"))
                }
            }.getOrDefault(emptyList())
        }.distinctBy { it.first }

        meta.malId?.let { mal ->
            candidates.firstOrNull { it.third == mal }?.let {
                showIdCache[meta.anilistId] = it.first
                return it.first
            }
        }
        val matchable = candidates.filter { it.third == null || meta.malId == null || it.third == meta.malId }
        val best = matchable.maxByOrNull { (_, t, _) -> titles.maxOfOrNull { AnimeText.titleScore(it, t) } ?: 0.0 }
        val bestScore = best?.let { (_, t, _) -> titles.maxOfOrNull { AnimeText.titleScore(it, t) } ?: 0.0 } ?: 0.0
        if (best != null && bestScore >= 0.35) {
            showIdCache[meta.anilistId] = best.first
            return best.first
        }
        return null
    }

    private suspend fun fetchSourcesCurrent(showId: String, audio: AnimeAudio, episode: Int): JsonElement? {
        val mat = ensureMaterial() ?: return null
        val ts = (System.currentTimeMillis() / 300_000L) * 300_000L
        val iv = MessageDigest.getInstance("SHA-256")
            .digest("${mat.epoch}:${mat.buildId}:$CURRENT_HASH:$ts:$CONTENT_LANE".toByteArray(StandardCharsets.UTF_8))
            .copyOfRange(0, 12)
        val plain = """{"v":1,"ts":$ts,"epoch":${mat.epoch},"buildId":"${mat.buildId}","qh":"$CURRENT_HASH","k":"$CONTENT_LANE"}"""
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(mat.key, "AES"), GCMParameterSpec(128, iv))
        val aaReq = (byteArrayOf(1) + iv + cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))).toByteString().base64()

        val vars = buildJsonObject {
            put("showId", showId); put("translationType", audio.key); put("episodeString", episode.toString())
        }.toString()
        val ext = buildJsonObject {
            putJsonObject("persistedQuery") { put("version", 1); put("sha256Hash", CURRENT_HASH) }
            put("k", CONTENT_LANE); put("aaReq", aaReq)
        }.toString()
        val url = "$CURRENT_ORIGIN/api".toHttpUrl().newBuilder()
            .addQueryParameter("variables", vars).addQueryParameter("extensions", ext).build().toString()
        val hdrs = mapOf("Origin" to SITE_URL, "Referer" to "$SITE_URL/anime/", "x-build-id" to mat.buildId)
        val root = AnimeHttp.getJson(client, json, url, hdrs) as? JsonObject ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val enc = data.str("tobeparsed")
        return if (!enc.isNullOrBlank()) {
            val env = enc.decodeBase64()?.toByteArray() ?: return null
            if (env.size <= 29 || env[0].toInt() != 1) return null
            val dec = Cipher.getInstance("AES/GCM/NoPadding")
            dec.init(Cipher.DECRYPT_MODE, SecretKeySpec(mat.key, "AES"), GCMParameterSpec(128, env.copyOfRange(1, 13)))
            val decStr = dec.doFinal(env.copyOfRange(13, env.size)).toString(StandardCharsets.UTF_8)
            json.parseToJsonElement(decStr)
        } else {
            data["episode"]
        }
    }

    private suspend fun fetchSourcesLegacy(showId: String, audio: AnimeAudio, episode: Int): JsonElement? {
        val vars = buildJsonObject {
            put("showId", showId); put("translationType", audio.key); put("episodeString", episode.toString())
        }.toString()
        val ext = buildJsonObject {
            putJsonObject("persistedQuery") { put("version", 1); put("sha256Hash", LEGACY_HASH) }
        }.toString()
        val url = LEGACY_API.toHttpUrl().newBuilder()
            .addQueryParameter("variables", vars).addQueryParameter("extensions", ext).build().toString()
        val root = AnimeHttp.getJson(client, json, url, mapOf("Referer" to API_REFERER, "Origin" to API_ORIGIN)) as? JsonObject ?: return null
        val data = root["data"] as? JsonObject ?: return null
        val enc = data.str("tobeparsed")
        return if (!enc.isNullOrBlank()) {
            val bytes = enc.decodeBase64()?.toByteArray() ?: return null
            if (bytes.size <= 29) return null
            val ctr = bytes.copyOfRange(1, 13) + byteArrayOf(0, 0, 0, 2)
            val key = MessageDigest.getInstance("SHA-256").digest("Xot36i3lK3:v1".toByteArray(StandardCharsets.UTF_8))
            val cipher = Cipher.getInstance("AES/CTR/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(ctr))
            val pt = cipher.doFinal(bytes.copyOfRange(13, bytes.size - 16)).toString(StandardCharsets.UTF_8)
            json.parseToJsonElement(pt)
        } else {
            data["episode"]
        }
    }

    private suspend fun ensureMaterial(): Material? {
        val now = System.currentTimeMillis()
        cachedMaterial?.takeIf { now < it.expiresAt }?.let { return it }
        val html = runCatching { AnimeHttp.getText(client, "$SITE_URL/") }.getOrNull() ?: return null
        val entryPath = Regex("""import\("([^"]*/entry/app\.[^"]*\.js)"\)""").find(html)?.groupValues?.get(1) ?: return null
        val entryUrl = AnimeText.absoluteUrl("$SITE_URL/", entryPath)
        val appJs = runCatching { AnimeHttp.getText(client, entryUrl) }.getOrNull() ?: return null
        val chunks = Regex("""["'](\.\.?/[\w./-]+\.js)["']""").findAll(appJs)
            .map { it.groupValues[1] }.distinct().sortedByDescending { it.contains("/chunks/") }.take(35).toList()

        for (ref in chunks) {
            val chunkUrl = AnimeText.absoluteUrl(entryUrl, ref)
            val js = runCatching { AnimeHttp.getText(client, chunkUrl) }.getOrNull() ?: continue
            if (!js.contains("aaReq")) continue
            val build = parseBuildBundle(js) ?: continue
            val mask = deriveMask(build.first, build.second, build.third) ?: continue
            val epoch = now / (7L * 24 * 3600 * 1000L)
            val host = SITE_URL.toHttpUrl().host
            val bootTok = bootToken(mask, build.first, epoch, host, build.third)
            val bootRes = runCatching {
                AnimeHttp.getJson(
                    client, json,
                    "$CURRENT_ORIGIN/client-crypto/v1/bootstrap?buildId=${build.first}&k=$CONTENT_LANE",
                    mapOf("x-build-id" to build.first, "x-aa-boot" to bootTok, "Origin" to SITE_URL, "Referer" to "$SITE_URL/")
                ) as? JsonObject
            }.getOrNull() ?: continue
            val partB = bootRes.str("partB")?.decodeBase64()?.toByteArray() ?: continue
            val bEpoch = (bootRes["epoch"] as? JsonPrimitive)?.longOrNull ?: epoch
            if (partB.size < 32) continue
            val finalKey = ByteArray(32) { i -> (partB[i].toInt() xor mask[i % mask.size].toInt()).toByte() }
            return Material(finalKey, bEpoch, build.first, now + 6 * 3600_000L).also { cachedMaterial = it }
        }
        return null
    }

    private fun parseBuildBundle(js: String): Triple<String, List<String>, CryptoScheme>? {
        val tables = mutableMapOf<String, List<String>>()
        Regex("""function\s+([A-Za-z0-9_$]+)\(\)\{var\s+[A-Za-z0-9_$]+=\[""").findAll(js).forEach { m ->
            val open = m.range.last
            val items = readStringArray(js, open)
            if (items != null) tables[m.groupValues[1]] = items
        }
        if (tables.isEmpty()) return null
        val bases = mutableMapOf<String, Pair<String, Int>>()
        Regex("""function\s+([A-Za-z0-9_$]+)\([^)]*\)\{var\s+[A-Za-z0-9_$]+=([A-Za-z0-9_$]+)\(\);return\s+\1=function[^}]*-(\d+)""").findAll(js).forEach { m ->
            val tName = m.groupValues[2]
            if (tName in tables) bases[m.groupValues[1]] = tName to (m.groupValues[3].toIntOrNull() ?: 0)
        }
        if (bases.isEmpty()) return null
        val callPattern = Regex("""([A-Za-z0-9_$]+)\((-?\d+)(?:,(-?\d+))?\)""")
        for (arrMatch in Regex("""\[([^\[\]]{20,400})\]""").findAll(js)) {
            val elems = arrMatch.groupValues[1].split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (elems.size != 4) continue
            val firstBase = callPattern.find(elems[0])?.groupValues?.get(1)?.let { bases[it] } ?: continue
            val table = tables[firstBase.first] ?: continue
            val stmtStart = js.lastIndexOf("const ", arrMatch.range.first).takeIf { it >= 0 } ?: continue
            val buildCall = callPattern.find(js.substring(stmtStart, arrMatch.range.first))?.value ?: continue
            for (rot in table.indices) {
                val seeds = elems.mapNotNull { el ->
                    val parts = callPattern.findAll(el).mapNotNull { cm ->
                        val b = bases[cm.groupValues[1]] ?: return@mapNotNull null
                        val tbl = tables[b.first] ?: return@mapNotNull null
                        val arg = cm.groupValues[2].toIntOrNull() ?: return@mapNotNull null
                        val idx = ((arg - b.second + rot) % tbl.size + tbl.size) % tbl.size
                        tbl[idx]
                    }.toList()
                    parts.joinToString("").takeIf { it.length >= 10 }
                }
                if (seeds.size != 4) continue
                val cm = callPattern.matchEntire(buildCall) ?: continue
                val b = bases[cm.groupValues[1]] ?: continue
                val tbl = tables[b.first] ?: continue
                val arg = cm.groupValues[2].toIntOrNull() ?: continue
                val bid = tbl[((arg - b.second + rot) % tbl.size + tbl.size) % tbl.size]
                if (bid.isNotBlank() && bid.all(Char::isDigit)) {
                    return Triple(bid, seeds, CryptoScheme())
                }
            }
        }
        return null
    }

    private fun readStringArray(js: String, openBracket: Int): List<String>? {
        val out = mutableListOf<String>()
        var i = openBracket + 1
        while (i < js.length) {
            when (val ch = js[i]) {
                ']' -> return out
                ',', ' ' -> i++
                '"', '\'' -> {
                    val sb = StringBuilder()
                    i++
                    while (i < js.length && js[i] != ch) {
                        if (js[i] == '\\' && i + 1 < js.length) { sb.append(js[i + 1]); i += 2 }
                        else { sb.append(js[i]); i++ }
                    }
                    if (i >= js.length) return null
                    out += sb.toString()
                    i++
                }
                else -> return null
            }
        }
        return null
    }

    private fun deriveMask(buildId: String, seeds: List<String>, scheme: CryptoScheme): ByteArray? {
        if (buildId.isEmpty() || seeds.size != 4) return null
        val stream = ByteArray(32) { i -> (buildId[i % buildId.length].code xor ((i * scheme.saltMul + scheme.saltAdd) and 0xff)).toByte() }
        val mask = ByteArray(32)
        seeds.forEachIndexed { sIdx, seed ->
            val bytes = seed.decodeBase64()?.toByteArray() ?: return null
            if (bytes.size < 8) return null
            repeat(8) { off ->
                mask[sIdx * 8 + off] = ((bytes[off].toInt() and 0xff) xor (stream[sIdx * 8 + off].toInt() and 0xff) xor ((sIdx * scheme.fragMul + off * scheme.fragAdd) and 0xff)).toByte()
            }
        }
        return mask
    }

    private fun bootToken(mask: ByteArray, buildId: String, epoch: Long, host: String, scheme: CryptoScheme): String {
        val hmac1 = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(mask, "HmacSHA256")); doFinal("${scheme.bootPrefix}$buildId".toByteArray()) }
        val msg = "$buildId:$KEY_GROUP:$host:$epoch:$CONTENT_LANE"
        val hmac2 = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(hmac1, "HmacSHA256")); doFinal(msg.toByteArray()) }
        return hmac2.joinToString("") { "%02x".format(it) }
    }

    private fun decodeXorSourceUrl(value: String): String {
        val (payload, idx) = when {
            value.startsWith("--") -> value.drop(2) to 3
            value.startsWith("#-") -> value.drop(2) to 2
            value.startsWith("##") -> value.drop(2) to 1
            value.startsWith("-#") -> value.drop(2) to 4
            value.startsWith("#") -> value.drop(1) to 0
            else -> return value
        }
        val bytes = runCatching { payload.chunked(2).map { it.toInt(16) } }.getOrNull() ?: return value
        val mask = XOR_MASKS[idx]
        return String(CharArray(bytes.size) { i -> ((bytes[i] xor mask) and 0xff).toChar() })
            .replace("/clock?", "/clock.json?").let { if (it.endsWith("/clock")) "$it.json" else it }
    }

    private fun parseSubtitles(value: JsonElement?): List<SubtitleTrackDto> {
        val out = mutableListOf<SubtitleTrackDto>()
        fun visit(el: JsonElement?) {
            when (el) {
                is JsonArray -> el.forEach(::visit)
                is JsonObject -> {
                    val u = el.str("url") ?: el.str("src") ?: el.str("file") ?: el.str("link")
                    if (!u.isNullOrBlank() && Regex("""\.(?:vtt|srt|ass|ssa)(?:[?#]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(u)) {
                        val lbl = el.str("label") ?: el.str("name") ?: el.str("language") ?: "Subtitle"
                        val lang = AnimeText.normalizeLang(el.str("language") ?: el.str("lang") ?: lbl)
                        out += SubtitleTrackDto(lang, lbl, src = AnimeText.absoluteUrl(PLAYER_REFERER, u))
                    }
                    el.values.forEach(::visit)
                }
                else -> Unit
            }
        }
        visit(value)
        return out.distinctBy { it.src }
    }

    private companion object {
        const val SITE_URL = "https://mkissa.to"
        const val CURRENT_ORIGIN = "https://api.mkissa.net"
        const val LEGACY_API = "https://api.allanime.day/api"
        const val API_REFERER = "https://youtu-chan.com/"
        const val API_ORIGIN = "https://youtu-chan.com"
        const val PLAYER_REFERER = "https://allanime.day/"
        const val CONTENT_LANE = "k7"
        const val KEY_GROUP = "mkissa"
        const val CURRENT_HASH = "f4662f4b7510b26795dd53ef824a0bf1740fbbc5d1273fab18222ac831bca8d0"
        const val LEGACY_HASH = "d405d0edd690624b66baba3068e0edc3ac90f1597d898a1ec8db4e5c43c00fec"
        val XOR_MASKS = arrayOf("allanimenews", "1234567890123456789", "1234567890123456789012345", "s5feqxw21", "feqx1")
            .map { k -> k.fold(0) { acc, c -> acc xor c.code } }.toIntArray()
        const val SEARCH_GQL = "query(\$search: SearchInput, \$limit: Int, \$page: Int, \$translationType: VaildTranslationTypeEnumType, \$countryOrigin: VaildCountryOriginEnumType) { shows(search: \$search, limit: \$limit, page: \$page, translationType: \$translationType, countryOrigin: \$countryOrigin) { edges { _id name englishName malId availableEpisodes } } }"
    }
}
