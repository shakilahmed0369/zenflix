package com.zenflix.core.network.anime

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.zenflix.core.model.AnimeAudio
import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.model.AnimeProviderCatalog
import com.zenflix.core.model.AnimeResolvedStream
import com.zenflix.core.model.AnimeStreamKind
import com.zenflix.core.model.SkipSegment
import com.zenflix.core.model.SubtitleTrackDto
import com.zenflix.core.network.di.AnimeOkHttp
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.OkHttpClient
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates a shared hidden WebView on the main thread for providers whose
 * endpoints bind Cloudflare clearance or WASM handshakes to a real Chromium engine
 * (AnimePahe, ReAnime/Flixcloud, Hanime).
 */
@Singleton
class HiddenWebViewCoordinator @Inject constructor(
    @ApplicationContext private val appContext: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val mutex = Mutex()
    private val counter = AtomicLong(0)

    @Volatile private var webView: WebView? = null
    @Volatile private var paheClearanceAtMs: Long = 0L

    private suspend fun ensureView(): WebView = withContext(Dispatchers.Main.immediate) {
        webView?.let { return@withContext it }
        createWebView().also { webView = it }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        return WebView(appContext).apply {
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                allowFileAccess = false
                allowContentAccess = false
                setSupportMultipleWindows(false)
                userAgentString = userAgentString.replace("; wv", "")
            }
            webChromeClient = object : WebChromeClient() {
                override fun onCreateWindow(
                    view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message?
                ): Boolean = false
            }
        }
    }

    private fun resetViewOnMain(wv: WebView?) {
        mainHandler.post {
            if (webView === wv) {
                webView = null
            }
            runCatching {
                wv?.stopLoading()
                wv?.loadUrl("about:blank")
                wv?.destroy()
            }
        }
    }

    private fun installSafeClient(wv: WebView, client: WebViewClient) {
        wv.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean =
                client.shouldOverrideUrlLoading(view, request)

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? =
                client.shouldInterceptRequest(view, request)

            override fun onPageFinished(view: WebView?, url: String?) =
                client.onPageFinished(view, url)

            @Suppress("DEPRECATION")
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                if (webView === view) webView = null
                return true
            }
        }
    }

    suspend fun paheFetchText(path: String, timeoutMs: Long = 12_000L): String? = mutex.withLock {
        val wv = runCatching { ensureView() }.getOrNull() ?: return@withLock null
        val origin = "https://animepahe.pw"
        withContext(Dispatchers.Main.immediate) {
            installSafeClient(wv, object : WebViewClient() {})
        }
        if (!ensureOriginReady(wv, origin, timeoutMs)) return@withLock null
        val jobId = "j${counter.incrementAndGet()}"
        val jsLiteral = org.json.JSONObject.quote(path)
        val script = """
            (function() {
              if (window.__zfPaheJob !== '$jobId') {
                window.__zfPaheJob = '$jobId';
                window.__zfPaheOut = '';
                fetch($jsLiteral, { headers: { 'X-Requested-With': 'XMLHttpRequest' } })
                  .then(function(r) { return r.text().then(function(t) { return r.status + '~~' + t; }); })
                  .then(function(v) { window.__zfPaheOut = v; })
                  .catch(function(e) { window.__zfPaheOut = '0~~' + e; });
                return '';
              }
              return window.__zfPaheOut || '';
            })()
        """.trimIndent()
        val raw = pollJs(wv, script, timeoutMs) ?: return@withLock null
        val code = raw.substringBefore("~~").toIntOrNull() ?: return@withLock null
        val body = raw.substringAfter("~~", "")
        if (code == 200) {
            paheClearanceAtMs = SystemClock.elapsedRealtime()
            body
        } else null
    }

    suspend fun loadDocument(url: String, referer: String, timeoutMs: Long = 12_000L): String? = mutex.withLock {
        val wv = runCatching { ensureView() }.getOrNull() ?: return@withLock null
        val host = runCatching { URI(url).host.orEmpty() }.getOrDefault("")
        withContext(Dispatchers.Main.immediate) {
            installSafeClient(wv, object : WebViewClient() {})
            wv.loadUrl(url, mapOf("Referer" to referer))
        }
        val check = "(document.readyState === 'complete' && location.host === '$host') ? document.documentElement.outerHTML : ''"
        val html = pollJs(wv, check, timeoutMs)
        withContext(Dispatchers.Main.immediate) { wv.loadUrl("about:blank") }
        html
    }

    suspend fun captureFlixcloudHls(embedUrl: String, referer: String, timeoutMs: Long = 10_000L): Pair<String, String?>? =
        mutex.withLock {
            val wv = runCatching { ensureView() }.getOrNull() ?: return@withLock null
            val deferred = CompletableDeferred<Pair<String, String?>?>()
            val id = counter.incrementAndGet().toString()
            val bridge = object {
                @JavascriptInterface
                fun onResolved(reqId: String, hlsUrl: String, key: String) {
                    if (reqId == id && hlsUrl.contains(".m3u8", true)) {
                        deferred.complete(hlsUrl to key.ifBlank { null })
                    }
                }
            }
            val captureJs = """
                (function() {
                  if (window.__zfFlixHooked) return;
                  window.__zfFlixHooked = true;
                  var report = function(u, k) {
                    if (u && u.indexOf('.m3u8') !== -1 && window.ZenflixFlix) {
                      window.ZenflixFlix.onResolved('$id', u, k || '');
                    }
                  };
                  var origFetch = window.fetch;
                  if (origFetch) {
                    window.fetch = function() {
                      var url = arguments[0] && (arguments[0].url || arguments[0]);
                      if (typeof url === 'string') report(url, window.__zfPlaylistKey || '');
                      return origFetch.apply(this, arguments);
                    };
                  }
                  var origOpen = XMLHttpRequest.prototype.open;
                  XMLHttpRequest.prototype.open = function(m, u) {
                    if (typeof u === 'string') report(u, window.__zfPlaylistKey || '');
                    return origOpen.apply(this, arguments);
                  };
                  var vids = document.querySelectorAll('video,audio');
                  for (var i = 0; i < vids.length; i++) { vids[i].muted = true; vids[i].pause(); }
                })();
            """.trimIndent()

            withContext(Dispatchers.Main.immediate) {
                wv.addJavascriptInterface(bridge, "ZenflixFlix")
                installSafeClient(wv, object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript(captureJs, null)
                    }

                    override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                        val u = request?.url?.toString().orEmpty()
                        if (u.contains(".m3u8", true) && !deferred.isCompleted) {
                            mainHandler.postDelayed({
                                if (!deferred.isCompleted) deferred.complete(u to null)
                            }, 250L)
                        }
                        return null
                    }
                })
                wv.loadUrl(embedUrl, mapOf("Referer" to referer))
            }

            val res = withTimeoutOrNull(timeoutMs) { deferred.await() }
            withContext(Dispatchers.Main.immediate) {
                wv.removeJavascriptInterface("ZenflixFlix")
                wv.loadUrl("about:blank")
            }
            res
        }

    suspend fun captureHanimeSources(slug: String, timeoutMs: Long = 16_000L): List<Pair<String, Int?>> =
        mutex.withLock {
            val wv = runCatching { ensureView() }.getOrNull() ?: return@withLock emptyList()
            val target = "https://hanime.tv/videos/hentai/$slug"
            withContext(Dispatchers.Main.immediate) {
                installSafeClient(wv, object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        view?.evaluateJavascript(
                            "document.querySelectorAll('video').forEach(function(v){v.muted=true;v.pause();});",
                            null
                        )
                    }
                })
                wv.loadUrl(target)
            }
            val hookJs = """
                (function() {
                  if (!window.__zfHanimeHooked) {
                    window.__zfHanimeHooked = true;
                    window.__zfHanimeSources = '';
                    var origParse = JSON.parse;
                    JSON.parse = function(t) {
                      var res = origParse.apply(this, arguments);
                      try {
                        if (res && Array.isArray(res.sources) && res.sources.length > 0) {
                          window.__zfHanimeSources = JSON.stringify(res.sources);
                        }
                      } catch(e) {}
                      return res;
                    };
                  }
                  return window.__zfHanimeSources || '';
                })()
            """.trimIndent()
            val raw = pollJs(wv, hookJs, timeoutMs)
            withContext(Dispatchers.Main.immediate) { wv.loadUrl("about:blank") }
            if (raw.isNullOrBlank()) return@withLock emptyList()
            val arr = runCatching { Json.parseToJsonElement(raw) as? JsonArray }.getOrNull() ?: return@withLock emptyList()
            arr.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val kind = o.str("kind")
                val src = o.str("src") ?: return@mapNotNull null
                if (kind == "normal") src to o.intVal("height") else null
            }.sortedByDescending { it.second ?: 0 }
        }

    suspend fun extractComixKey(
        baseUrl: String,
        secureSource: String,
        timeoutMs: Long = 20_000L
    ): String? = mutex.withLock {
        val wv = runCatching { ensureView() }.getOrNull() ?: return@withLock null
        val recordHolders = """
            const keyHolders = new Set();
            Object.defineProperty = new Proxy(Object.defineProperty, {
                apply(define, self, args) {
                    const holder = Reflect.apply(define, self, args);
                    keyHolders.add(holder);
                    return holder;
                }
            });
        """.trimIndent()
        val findKeyJs = """
            (() => {
                if (typeof keyHolders === 'undefined') return '';
                for (const holder of keyHolders) {
                    for (const name of Object.getOwnPropertyNames(holder)) {
                        try {
                            const value = holder[name];
                            if (!value || typeof value !== 'object' || typeof value.kid !== 'string' || typeof value.material !== 'function') continue;
                            const material = value.material();
                            if (material && material.length === 1088) return [value.kid, ...material].join(',');
                        } catch (e) {
                            continue;
                        }
                    }
                }
                return '';
            })()
        """.trimIndent()
        val html = "<script>$recordHolders</script><script type=\"module\">$secureSource</script>"
        withContext(Dispatchers.Main.immediate) {
            installSafeClient(wv, object : WebViewClient() {})
            wv.loadDataWithBaseURL(baseUrl, html, "text/html", "UTF-8", null)
        }
        val captured = pollJs(wv, findKeyJs, timeoutMs)
        withContext(Dispatchers.Main.immediate) { wv.loadUrl("about:blank") }
        captured
    }

    private suspend fun ensureOriginReady(wv: WebView, origin: String, timeoutMs: Long): Boolean {
        val currentHost = withContext(Dispatchers.Main.immediate) {
            runCatching { URI(wv.url.orEmpty()).host.orEmpty() }.getOrDefault("")
        }
        val targetHost = URI(origin).host
        if (currentHost == targetHost && SystemClock.elapsedRealtime() - paheClearanceAtMs < 15 * 60_000L) {
            return true
        }
        withContext(Dispatchers.Main.immediate) { wv.loadUrl("$origin/") }
        val check = "(document.readyState === 'complete' && location.host === '$targetHost' && !document.title.includes('Just a moment')) ? 'OK' : ''"
        return pollJs(wv, check, timeoutMs) == "OK"
    }

    private suspend fun pollJs(wv: WebView, script: String, timeoutMs: Long): String? {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val valDeferred = CompletableDeferred<String?>()
            withContext(Dispatchers.Main.immediate) {
                wv.evaluateJavascript(script) { result ->
                    val decoded = decodeEvalResult(result)
                    valDeferred.complete(decoded)
                }
            }
            val value = withTimeoutOrNull(2_000L) { valDeferred.await() }
            if (!value.isNullOrBlank()) return value
            delay(250L)
        }
        return null
    }

    private fun decodeEvalResult(raw: String?): String? {
        if (raw == null || raw == "null" || raw == "\"\"") return null
        return runCatching {
            val el = Json.parseToJsonElement(raw)
            (el as? JsonPrimitive)?.contentOrNull
        }.getOrNull()
    }
}

@Singleton
class PaheProvider @Inject constructor(
    private val json: Json,
    private val webViewCoordinator: HiddenWebViewCoordinator
) : AnimeSourceProvider {
    override val id: String = "animepahe"
    private val sessionCache = ConcurrentHashMap<Int, String>()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val seriesSession = resolveSession(context.metadata) ?: return emptyList()
        val epSession = findEpisodeSession(seriesSession, context.episode) ?: return emptyList()
        val playHtml = webViewCoordinator.paheFetchText("/play/$seriesSession/$epSession") ?: return emptyList()

        val variants = parseVariants(playHtml)
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val chosen = pickVariant(variants, audio, avoidAv1 = context.isTv)
            if (chosen == null && audio == AnimeAudio.DUB) continue
            val kwikUrl = chosen?.first ?: Regex("""let\s+url\s*=\s*["']([^"']+)["']""").find(playHtml)?.groupValues?.get(1)
                ?.takeIf { it.contains("kwik", true) } ?: continue
            val embedHtml = webViewCoordinator.loadDocument(kwikUrl, "https://animepahe.pw/") ?: continue
            val unpacked = if (JsPackerUnpacker.detect(embedHtml)) JsPackerUnpacker.unpackAll(embedHtml) else null
            val playlist = Regex("""https?://[^\s'"\\]+\.m3u8[^\s'"\\]*""").find(unpacked ?: embedHtml)?.value ?: continue
            val kwikOrigin = AnimeText.originOf(kwikUrl).ifBlank { "https://kwik.cx" } + "/"
            out += AnimeResolvedStream(
                providerId = id,
                providerLabel = label,
                url = playlist,
                kind = AnimeStreamKind.HLS,
                audio = audio,
                qualityLabel = chosen?.second ?: "Kwik",
                headers = mapOf("Referer" to kwikOrigin)
            )
        }
        return out
    }

    private suspend fun resolveSession(meta: AnimeMetadataInfo): String? {
        sessionCache[meta.anilistId]?.let { return it }
        val titles = meta.allTitles.take(3)
        for (t in titles) {
            val text = webViewCoordinator.paheFetchText("/api?m=search&l=8&q=${AnimeText.urlEncode(t)}") ?: continue
            val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: continue
            val candidates = (root["data"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.str("session") }.take(3)
            for (sess in candidates) {
                val page = webViewCoordinator.paheFetchText("/anime/$sess") ?: continue
                val al = Regex("""anilist\.co/anime/(\d+)""").find(page)?.groupValues?.get(1)?.toIntOrNull()
                val mal = Regex("""myanimelist\.net/anime/(\d+)""").find(page)?.groupValues?.get(1)?.toIntOrNull()
                if (al == meta.anilistId || (meta.malId != null && mal == meta.malId)) {
                    sessionCache[meta.anilistId] = sess
                    return sess
                }
            }
        }
        return null
    }

    private suspend fun findEpisodeSession(seriesSession: String, episode: Int): String? {
        val firstRaw = webViewCoordinator.paheFetchText("/api?m=release&id=$seriesSession&sort=episode_asc&page=1") ?: return null
        val first = runCatching { json.parseToJsonElement(firstRaw) as? JsonObject }.getOrNull() ?: return null
        val rows1 = (first["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val nums1 = rows1.mapNotNull { it.intVal("episode") }
        val offset = ((nums1.minOrNull() ?: 1) - 1).coerceAtLeast(0)
        rows1.firstOrNull { it.intVal("episode") == episode + offset }?.str("session")?.let { return it }

        val perPage = first.intVal("per_page")?.takeIf { it > 0 } ?: return null
        val lastPage = first.intVal("last_page") ?: 1
        val guess = ((episode - 1) / perPage) + 1
        if (guess in 2..lastPage) {
            val gRaw = webViewCoordinator.paheFetchText("/api?m=release&id=$seriesSession&sort=episode_asc&page=$guess")
            val gObj = gRaw?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }
            (gObj?.get("data") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                .firstOrNull { it.intVal("episode") == episode + offset }?.str("session")?.let { return it }
        }
        return null
    }

    private data class Variant(val url: String, val fansub: String, val res: Int?, val audio: String, val av1: Boolean)

    private fun parseVariants(html: String): List<Variant> =
        Regex("""<button\b([^>]*\bdata-src\s*=[^>]*)>""", RegexOption.IGNORE_CASE).findAll(html).mapNotNull { m ->
            val attrs = m.groupValues[1]
            val src = AnimeText.attr(attrs, "data-src").takeIf { it.contains("kwik", true) } ?: return@mapNotNull null
            Variant(
                url = src,
                fansub = AnimeText.attr(attrs, "data-fansub"),
                res = AnimeText.attr(attrs, "data-resolution").toIntOrNull(),
                audio = AnimeText.attr(attrs, "data-audio").lowercase().ifBlank { "jpn" },
                av1 = AnimeText.attr(attrs, "data-av1") == "1"
            )
        }.toList()

    private fun pickVariant(variants: List<Variant>, audio: AnimeAudio, avoidAv1: Boolean): Pair<String, String>? {
        val wantsDub = audio == AnimeAudio.DUB
        val chosen = variants.filter { (it.audio != "jpn") == wantsDub }.maxWithOrNull(
            compareBy<Variant> { if (wantsDub && it.audio == "eng") 1 else 0 }
                .thenBy { if (avoidAv1 && it.av1) 0 else 1 }
                .thenBy { it.res ?: 0 }
        ) ?: return null
        val qLabel = buildString {
            append(chosen.fansub.ifBlank { "Kwik" })
            chosen.res?.let { append(" ${it}p") }
        }
        return chosen.url to qLabel
    }
}

@Singleton
class ReanimeProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val webViewCoordinator: HiddenWebViewCoordinator
) : AnimeSourceProvider {
    override val id: String = "reanime"

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val obj = runCatching {
            AnimeHttp.getJson(client, json, "$BASE/api/flix/${context.metadata.anilistId}/${context.episode}") as? JsonObject
        }.getOrNull() ?: return emptyList()
        val servers = (obj["servers"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val label = AnimeProviderCatalog.labelOf(id)
        val out = mutableListOf<AnimeResolvedStream>()

        for (audio in listOf(AnimeAudio.SUB, AnimeAudio.DUB)) {
            val accepted = if (audio == AnimeAudio.DUB) setOf("dub", "s-dub") else setOf("sub", "s-sub")
            val embeds = servers.mapNotNull { s ->
                val kind = s.str("dataType")?.lowercase() ?: return@mapNotNull null
                if (kind !in accepted) return@mapNotNull null
                var link = s.str("dataLink") ?: return@mapNotNull null
                if (audio == AnimeAudio.DUB && !Regex("""[?&]a=""").containsMatchIn(link)) {
                    link += if ('?' in link) "&a=1" else "?a=1"
                }
                link to (s.str("serverName") ?: "ReAnime")
            }.distinctBy { it.first }.sortedBy { if (it.second.equals("HD-2", true)) 0 else 1 }

            val primary = embeds.firstOrNull() ?: continue
            val embedHtml = runCatching {
                AnimeHttp.getText(client, primary.first, mapOf("Referer" to "$BASE/"))
            }.getOrDefault("")
            val subs = parseSubtitles(embedHtml)
            val skips = parseSkips(embedHtml)

            val captured = runCatching {
                webViewCoordinator.captureFlixcloudHls(primary.first, "$BASE/")
            }.getOrNull()
            if (captured != null) {
                val embedOrigin = AnimeText.originOf(primary.first).ifBlank { BASE } + "/"
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = captured.first, kind = AnimeStreamKind.HLS, audio = audio,
                    qualityLabel = "${primary.second} Native",
                    headers = mapOf("Referer" to embedOrigin),
                    subtitles = subs, skips = skips,
                    playlistKey = captured.second,
                    isMultiAudio = true
                )
            }
            embeds.take(2).forEach { (eUrl, sName) ->
                out += AnimeResolvedStream(
                    providerId = id, providerLabel = label,
                    url = eUrl, kind = AnimeStreamKind.EMBED, audio = audio,
                    qualityLabel = "$sName Embed",
                    headers = mapOf("Referer" to "$BASE/"),
                    subtitles = subs, skips = skips,
                    isMultiAudio = true
                )
            }
        }
        return out.distinctBy { "${it.url}_${it.audio}" }
    }

    private fun parseSubtitles(html: String): List<SubtitleTrackDto> {
        val open = Regex("""\bsubtitles\s*:\s*\[""", RegexOption.IGNORE_CASE).find(html)?.range?.last ?: return emptyList()
        val close = matchingBracket(html, open) ?: return emptyList()
        val arr = html.substring(open + 1, close)
        val out = mutableListOf<SubtitleTrackDto>()
        var i = 0
        var quote: Char? = null
        while (i < arr.length) {
            val ch = arr[i]
            when {
                quote != null -> if (ch == '\\') i++ else if (ch == quote) quote = null
                ch == '"' || ch == '\'' -> quote = ch
                ch == '{' -> {
                    val end = matchingBracket(arr, i) ?: break
                    val blk = arr.substring(i + 1, end)
                    val url = Regex("""url\s*:\s*"((?:\\.|[^"\\])*)"""").find(blk)?.groupValues?.get(1)?.replace("\\/", "/")
                    val lbl = Regex("""language\s*:\s*"((?:\\.|[^"\\])*)"""").find(blk)?.groupValues?.get(1) ?: "Subtitle"
                    if (!url.isNullOrBlank()) {
                        out += SubtitleTrackDto(AnimeText.normalizeLang(lbl), AnimeText.decodeEntities(lbl), src = AnimeText.decodeEntities(url))
                    }
                    i = end
                }
            }
            i++
        }
        return out.distinctBy { it.src }
    }

    private fun matchingBracket(s: String, openIdx: Int): Int? {
        val opener = s[openIdx]
        val closer = if (opener == '[') ']' else '}'
        var depth = 0
        var quote: Char? = null
        var i = openIdx
        while (i < s.length) {
            val c = s[i]
            when {
                quote != null -> if (c == '\\') i++ else if (c == quote) quote = null
                c == '"' || c == '\'' || c == '`' -> quote = c
                c == opener -> depth++
                c == closer -> { depth--; if (depth == 0) return i }
            }
            i++
        }
        return null
    }

    private fun parseSkips(html: String): List<SkipSegment> {
        fun cap(name: String): Pair<Double, Double>? =
            Regex("""${Regex.escape(name)}\s*:\s*\{\s*start\s*:\s*([0-9.]+)\s*,\s*end\s*:\s*([0-9.]+)""", RegexOption.IGNORE_CASE)
                .find(html)?.let {
                    val s = it.groupValues[1].toDoubleOrNull() ?: return@let null
                    val e = it.groupValues[2].toDoubleOrNull() ?: return@let null
                    if (e > s) s to e else null
                }
        val out = mutableListOf<SkipSegment>()
        cap("intro_chapter")?.let { out += SkipSegment("intro", it.first, it.second) }
        cap("outro_chapter")?.let { out += SkipSegment("credits", it.first, it.second) }
        return out
    }

    private companion object {
        const val BASE = "https://reanime.to"
    }
}

@Singleton
class HanimeProvider @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json,
    private val webViewCoordinator: HiddenWebViewCoordinator
) : AnimeSourceProvider {
    override val id: String = "hanime"

    data class HanimeVideo(val id: Int, val name: String, val slug: String, val searchTitles: String)
    @Volatile private var cachedCatalogue: Pair<List<HanimeVideo>, Long>? = null
    private val catMutex = Mutex()

    override suspend fun resolve(context: AnimeResolveContext): List<AnimeResolvedStream> {
        val cat = getCatalogue()
        if (cat.isEmpty()) return emptyList()
        val wanted = context.metadata.allTitles
        val grouped = cat.groupBy { it.slug.trim().replace(Regex("""-\d+$"""), "") }
        val matched = grouped.values.mapNotNull { eps ->
            val score = eps.maxOf { ep ->
                listOf(ep.name, ep.searchTitles).filter { it.isNotBlank() }.maxOfOrNull { cand ->
                    wanted.maxOfOrNull { AnimeText.diceWordsScore(it, cand) } ?: 0.0
                } ?: 0.0
            }
            if (score >= 0.85) eps to score else null
        }.maxByOrNull { it.second }?.first ?: return emptyList()

        val epVideo = matched.firstOrNull {
            val epNum = Regex("""-(\d+)$""").find(it.slug.trim())?.groupValues?.get(1)?.toIntOrNull() ?: 1
            epNum == context.episode
        } ?: return emptyList()

        val rungs = webViewCoordinator.captureHanimeSources(epVideo.slug)
        val label = AnimeProviderCatalog.labelOf(id)
        return rungs.map { (src, height) ->
            val abs = if (src.startsWith("http")) src else "https://hanime.tv$src"
            AnimeResolvedStream(
                providerId = id, providerLabel = label,
                url = abs, kind = AnimeStreamKind.HLS, audio = AnimeAudio.SUB,
                qualityLabel = height?.let { "${it}p" } ?: "HLS",
                headers = mapOf("Referer" to "https://hanime.tv/")
            )
        }
    }

    private suspend fun getCatalogue(): List<HanimeVideo> {
        val now = System.currentTimeMillis()
        cachedCatalogue?.takeIf { now - it.second < 24 * 3600_000L }?.let { return it.first }
        return catMutex.withLock {
            cachedCatalogue?.takeIf { System.currentTimeMillis() - it.second < 24 * 3600_000L }?.let { return@withLock it.first }
            val text = runCatching {
                AnimeHttp.getText(
                    client,
                    "https://guest.freeanimehentai.net/api/v11/search_hvs",
                    mapOf("Referer" to "https://hanime.tv/", "Origin" to "https://hanime.tv", "X-Signature-Version" to "web2")
                )
            }.getOrNull() ?: return@withLock emptyList()
            val el = runCatching { json.parseToJsonElement(text) }.getOrNull() ?: return@withLock emptyList()
            val arr = (el as? JsonArray) ?: ((el as? JsonObject)?.get("data") as? JsonArray) ?: return@withLock emptyList()
            val parsed = arr.mapNotNull { row ->
                val o = row as? JsonObject ?: return@mapNotNull null
                val vid = o.intVal("id") ?: return@mapNotNull null
                val slug = o.str("slug") ?: return@mapNotNull null
                HanimeVideo(vid, o.str("name").orEmpty(), slug, o.str("search_titles").orEmpty())
            }
            if (parsed.isNotEmpty()) cachedCatalogue = parsed to System.currentTimeMillis()
            parsed
        }
    }
}
