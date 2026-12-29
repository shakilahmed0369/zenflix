package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeResolvedStream
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.pow

data class AnimeResolveContext(
    val metadata: AnimeMetadataInfo,
    val episode: Int,
    val requestedAudio: AnimeAudio,
    val isTv: Boolean = false,
    val kartoonsToken: String = "",
    val riftFirebaseApiKey: String = ""
)

interface AnimeSourceProvider {
    val id: String
    suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream>
}

internal object AnimeHttp {
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    const val DESKTOP_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded".toMediaType()

    data class HttpResult(
        val code: Int,
        val finalUrl: String,
        val body: ByteArray,
        val headers: Headers
    ) {
        val isSuccessful: Boolean get() = code in 200..299
        val text: String get() = body.toString(Charsets.UTF_8)
    }

    suspend fun execute(client: OkHttpClient, request: Request): HttpResult =
        suspendCancellableCoroutine { cont ->
            val call = client.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val bytes = response.use { resp ->
                            val raw = resp.body?.bytes() ?: ByteArray(0)
                            HttpResult(
                                code = resp.code,
                                finalUrl = resp.request.url.toString(),
                                body = raw,
                                headers = resp.headers
                            )
                        }
                        if (cont.isActive) cont.resume(bytes)
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
            })
        }

    suspend fun getText(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): String {
        val res = getRaw(client, url, headers, userAgent)
        if (!res.isSuccessful) error("HTTP ${res.code} for ${url.substringBefore('?')}")
        return res.text
    }

    suspend fun getRaw(
        client: OkHttpClient,
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): HttpResult {
        val builder = Request.Builder().url(url).get()
            .header("User-Agent", userAgent)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(client, builder.build())
    }

    suspend fun postText(
        client: OkHttpClient,
        url: String,
        body: RequestBody,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): HttpResult {
        val builder = Request.Builder().url(url).post(body)
            .header("User-Agent", userAgent)
        headers.forEach { (k, v) -> builder.header(k, v) }
        return execute(client, builder.build())
    }

    suspend fun postJson(
        client: OkHttpClient,
        json: Json,
        url: String,
        payload: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): JsonElement {
        val res = postText(client, url, payload.toRequestBody(JSON_MEDIA_TYPE), headers, userAgent)
        if (!res.isSuccessful) error("HTTP ${res.code} for ${url.substringBefore('?')}")
        return json.parseToJsonElement(res.text)
    }

    suspend fun getJson(
        client: OkHttpClient,
        json: Json,
        url: String,
        headers: Map<String, String> = emptyMap(),
        userAgent: String = MOBILE_UA
    ): JsonElement {
        val text = getText(client, url, headers, userAgent)
        return json.parseToJsonElement(text)
    }
}

internal object AnimeText {
    private val quotedAttrCache = ConcurrentHashMap<String, Regex>()
    private val unquotedAttrCache = ConcurrentHashMap<String, Regex>()

    private val htmlTagRegex = Regex("<[^>]*>")
    private val whitespaceRegex = Regex("\\s+")
    private val decimalEntityRegex = Regex("&#(\\d+);")
    private val hexEntityRegex = Regex("&#x([0-9a-f]+);", RegexOption.IGNORE_CASE)
    private val nonAlnumRegex = Regex("[^a-z0-9]")

    private val seasonRegex = Regex("""\bSeason\s*0*(\d+)\b""", RegexOption.IGNORE_CASE)
    private val ordinalSeasonRegex = Regex("""\b0*(\d+)(?:st|nd|rd|th)\s+Season\b""", RegexOption.IGNORE_CASE)
    private val romanSeasonRegex = Regex("""\b(II|III|IV|V|VI)\s*$""", RegexOption.IGNORE_CASE)
    private val trailingSeasonRegex = Regex("""(?<![.#])\s([2-9])\s*$""")
    private val seasonSuffixRegex = Regex(
        """\s*[-–—:|(\[]?\s*\b(?:\d+(?:st|nd|rd|th)\s+)?(?:the\s+)?(?:final\s+)?season\b.*$""",
        RegexOption.IGNORE_CASE
    )
    private val hlsUrlRegex = Regex(
        """(?:https?:)?(?:\\/|/)[^"'\s<>]+?\.m3u8[^"'\s<>]*""",
        RegexOption.IGNORE_CASE
    )

    fun attr(tag: String, name: String): String {
        val quoted = quotedAttrCache.getOrPut(name) {
            Regex("\\b${Regex.escape(name)}\\s*=\\s*([\"'])(.*?)\\1", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        }.find(tag)?.groupValues?.get(2)
        val raw = quoted ?: unquotedAttrCache.getOrPut(name) {
            Regex("\\b${Regex.escape(name)}\\s*=\\s*([^\"'\\s>]+)", RegexOption.IGNORE_CASE)
        }.find(tag)?.groupValues?.get(1)
        return raw?.let(::decodeEntities).orEmpty()
    }

    fun stripTags(html: String): String =
        decodeEntities(html.replace(htmlTagRegex, " ").replace(whitespaceRegex, " ").trim())

    fun decodeEntities(value: String): String {
        if (!value.contains('&') && !value.contains('\\')) return value
        var out = value
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
        out = decimalEntityRegex.replace(out) { m ->
            m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: m.value
        }
        out = hexEntityRegex.replace(out) { m ->
            m.groupValues[1].toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: m.value
        }
        return out.replace("\\/", "/")
    }

    fun normalize(value: String): String = value.lowercase().replace(nonAlnumRegex, "")

    fun foldTitle(value: String): String = value.lowercase()
        .map { if (it.isLetterOrDigit() || it.isWhitespace()) it else ' ' }
        .joinToString("")
        .split(' ')
        .filter(String::isNotBlank)
        .joinToString(" ")

    fun bigramSimilarity(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        if (a == b) return 1.0
        if (a in b || b in a) return 0.86
        if (a.length < 2 || b.length < 2) return 0.0
        val counts = HashMap<String, Int>(a.length)
        for (i in 0 until a.length - 1) {
            val pair = a.substring(i, i + 2)
            counts[pair] = (counts[pair] ?: 0) + 1
        }
        var shared = 0
        for (i in 0 until b.length - 1) {
            val pair = b.substring(i, i + 2)
            val left = counts[pair] ?: 0
            if (left > 0) {
                shared++
                counts[pair] = left - 1
            }
        }
        return (2.0 * shared) / ((a.length - 1) + (b.length - 1))
    }

    fun titleScore(query: String, candidate: String): Double =
        bigramSimilarity(normalize(query), normalize(candidate))

    fun titleSelectionScore(query: String, candidate: String): Double {
        val a = normalize(query)
        val b = normalize(candidate)
        val sim = bigramSimilarity(a, b)
        if (a.isBlank() || b.isBlank() || a == b) return sim
        val ratio = minOf(a.length, b.length).toDouble() / maxOf(a.length, b.length)
        return sim * (0.6 + 0.4 * ratio)
    }

    fun diceWordsScore(left: String, right: String): Double {
        val a = foldTitle(left)
        val b = foldTitle(right)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        return bigramSimilarity(a, b)
    }

    fun seasonNumber(title: String): Int? {
        seasonRegex.find(title)?.let { return it.groupValues[1].toIntOrNull() }
        ordinalSeasonRegex.find(title)?.let { return it.groupValues[1].toIntOrNull() }
        romanSeasonRegex.find(title.trim())?.let {
            return when (it.groupValues[1].uppercase()) {
                "II" -> 2
                "III" -> 3
                "IV" -> 4
                "V" -> 5
                "VI" -> 6
                else -> null
            }
        }
        return trailingSeasonRegex.find(title.trim())?.groupValues?.get(1)?.toIntOrNull()
    }

    fun seasonHint(titles: List<String>): Int? = titles.firstNotNullOfOrNull(::seasonNumber)

    fun baseSeriesTitle(title: String): String =
        seasonSuffixRegex.replace(title, "").trim().trim('-', '–', '—', ':', '|', '(', '[').trim()

    fun absoluteUrl(base: String, value: String): String {
        if (value.startsWith("http://") || value.startsWith("https://")) return value
        if (value.startsWith("//")) return "https:$value"
        return runCatching { URI(base).resolve(value).toString() }.getOrDefault(value)
    }

    fun originOf(url: String): String = runCatching {
        URI(url).let { "${it.scheme}://${it.authority}" }
    }.getOrDefault("")

    fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    fun hlsUrls(html: String): List<String> {
        val out = linkedSetOf<String>()
        hlsUrlRegex.findAll(html).forEach { m ->
            val u = decodeEntities(m.value).replace("\\/", "/")
            out += if (u.startsWith("//")) "https:$u" else u
        }
        return out.toList()
    }

    fun normalizeLang(raw: String?): String {
        val v = raw.orEmpty().trim().lowercase()
        if (v.isBlank()) return "und"
        val word = v.substringBefore(' ').substringBefore('(').substringBefore('-').substringBefore('_')
        return LANG_MAP[word] ?: if (word.length in 2..3 && word.all(Char::isLetter)) word else "und"
    }

    private val LANG_MAP = mapOf(
        "english" to "en", "eng" to "en", "en" to "en",
        "spanish" to "es", "spa" to "es", "es" to "es",
        "portuguese" to "pt", "por" to "pt", "pt" to "pt",
        "french" to "fr", "fre" to "fr", "fra" to "fr", "fr" to "fr",
        "german" to "de", "ger" to "de", "deu" to "de", "de" to "de",
        "italian" to "it", "ita" to "it", "it" to "it",
        "arabic" to "ar", "ara" to "ar", "ar" to "ar",
        "russian" to "ru", "rus" to "ru", "ru" to "ru",
        "indonesian" to "id", "ind" to "id", "id" to "id",
        "korean" to "ko", "kor" to "ko", "ko" to "ko",
        "japanese" to "ja", "jpn" to "ja", "jap" to "ja", "ja" to "ja",
        "chinese" to "zh", "chi" to "zh", "zho" to "zh", "zh" to "zh",
        "thai" to "th", "tha" to "th", "th" to "th",
        "turkish" to "tr", "tur" to "tr", "tr" to "tr",
        "polish" to "pl", "pol" to "pl", "pl" to "pl",
        "vietnamese" to "vi", "vie" to "vi", "vi" to "vi",
        "malay" to "ms", "may" to "ms", "msa" to "ms", "ms" to "ms",
        "hindi" to "hi", "hin" to "hi", "hi" to "hi",
        "danish" to "da", "dutch" to "nl", "finnish" to "fi",
        "norwegian" to "no", "swedish" to "sv"
    )
}

internal object JsPackerUnpacker {
    private val packedRegex = Regex("""eval\(function\(p,a,c,k,e,[rd]?""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))
    private val extractRegex = Regex(
        """\}\s*\('((?:\\.|[^'\\])*)',\s*(\d+),\s*(\d+),\s*'((?:\\.|[^'\\])*)'\.split\('\|'\)""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE)
    )
    private val wordRegex = Regex("""\b\w+\b""")

    private const val ALPHA_52 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOP"
    private const val ALPHA_54 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQR"
    private const val ALPHA_62 = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val ALPHA_95 = " !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~"

    fun detect(script: String): Boolean = packedRegex.containsMatchIn(script)

    fun unpackAll(script: String): String? = extractRegex.findAll(script).mapNotNull { match ->
        val payload = match.groupValues[1]
        val radix = match.groupValues[2].toIntOrNull() ?: return@mapNotNull null
        val count = match.groupValues[3].toIntOrNull() ?: return@mapNotNull null
        val symbols = match.groupValues[4].split('|')
        if (symbols.size != count) return@mapNotNull null
        val alphabet = when {
            radix > 62 -> ALPHA_95
            radix > 54 -> ALPHA_62
            radix > 52 -> ALPHA_54
            else -> ALPHA_52
        }
        val lookup = alphabet.indices.associateBy(alphabet::get)
        fun unbase(token: String): Int {
            if (radix in 2..36) return token.toIntOrNull(radix) ?: 0
            var total = 0
            for (i in token.indices) {
                val ch = token[token.lastIndex - i]
                total += (radix.toDouble().pow(i) * (lookup[ch] ?: 0)).toInt()
            }
            return total
        }
        unescape(payload.replace(wordRegex) { m -> symbols.getOrNull(unbase(m.value)).orEmpty().ifEmpty(m::value) })
    }.joinToString(" ").takeIf(String::isNotBlank)

    private fun unescape(value: String): String = buildString(value.length) {
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c != '\\' || i == value.lastIndex) {
                append(c)
                i++
                continue
            }
            when (val next = value[i + 1]) {
                'n' -> append('\n')
                'r' -> append('\r')
                't' -> append('\t')
                '\\', '\'', '"' -> append(next)
                else -> append(c).append(next)
            }
            i += 2
        }
    }
}

internal fun <K, V> boundedLruMap(maxSize: Int): MutableMap<K, V> = Collections.synchronizedMap(
    object : LinkedHashMap<K, V>(maxSize, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxSize
    }
)

internal fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
internal fun JsonObject.intVal(key: String): Int? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()
internal fun JsonObject.doubleVal(key: String): Double? = (this[key] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()
internal fun JsonObject.boolVal(key: String): Boolean? = (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()
