package com.zenflix.core.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.zenflix.core.network.VidSrcApiClient
import com.zenflix.core.network.ZenflixHttpConfig
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object EmbedWebViewFactory {

    private val allowedPlayerDomains = setOf(
        "beamcube.top",
        "ani.pm",
        "anipm.pk",
        "ani.nz",
        "ani.vg",
        "settlar.io",
        "cinesrc.st",
        "starlantern.top",
        "rentasolarpanel.top",
        "megaplay.buzz",
        "hianimes.re",
        "flixcloud.cc",
        "kwik.cx",
        "otakuvid.online",
        "bibiemb.xyz",
        "vibeplayer.net",
        "abyssplayer.com",
        "vidmoly.to",
        "vidmoly.net",
        "emturbovid.com",
        "gdmirrorbot.nl",
        "toonstream.co",
        "ok.ru",
        "dailymotion.com",
        "rumble.com",
        "codedew.com",
        "anikai.cc",
        "anikai.to",
        "anineko.to",
        "animegg.org",
        "yourupload.com",
        "mp4upload.com",
        "streamtape.com",
        "rubystm.com",
        "vidcloud.co",
        "filemoon.sx",
        "streamwish.to"
    ) + VidSrcApiClient.VID_SRC_DOMAINS

    // Trusted CDN/font/script/image hosts used by the embed players themselves.
    private val allowedAssetDomains = setOf(
        "jsdelivr.net",
        "jquery.com",
        "gstatic.com",
        "googleapis.com",
        "image.tmdb.org"
    )

    private val knownAdOrScamHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "popads.net", "popcash.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "juicyads.net", "trafficjunky.net",
        "cloudflareinsights.com", "mc.yandex.ru", "histats.com", "onclicka.com",
        "monetag.com", "acscdn.com", "profiton.net", "profitablecpmrate.com",
        "realsrv.com", "tsyndicate.com", "chaturbate.com", "pushance.com",
        "valvaunlimb.click"
    )

    private fun emptyWebResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun emptyScriptResponse(): WebResourceResponse =
        WebResourceResponse(
            "application/javascript",
            "utf-8",
            200,
            "OK",
            emptyMap(),
            ByteArrayInputStream(ByteArray(0))
        )

    private fun hostMatches(host: String, domain: String): Boolean =
        host == domain || host.endsWith(".$domain")

    private fun isAllowedPlayerHost(host: String): Boolean =
        allowedPlayerDomains.any { hostMatches(host, it) }

    private fun isAllowedAssetHost(host: String): Boolean =
        allowedAssetDomains.any { hostMatches(host, it) }

    private fun isBlockedHost(host: String): Boolean =
        knownAdOrScamHosts.any { hostMatches(host, it) }

    private fun isVidSrcHost(host: String): Boolean =
        VidSrcApiClient.isVidSrcHost(host)

    fun isVidSrcUrl(url: String): Boolean {
        val host = runCatching { Uri.parse(url).host }.getOrNull()?.lowercase().orEmpty()
        return host.isNotEmpty() && isVidSrcHost(host)
    }

    fun requestHeadersFor(embedUrl: String, customHeaders: Map<String, String> = emptyMap()): Map<String, String> {
        if (customHeaders.isNotEmpty()) return customHeaders
        val host = runCatching { Uri.parse(embedUrl).host }.getOrNull()?.lowercase().orEmpty()
        val referer = if (host.isNotEmpty() && isVidSrcHost(host)) {
            "https://$host/"
        } else {
            "https://embed.beamcube.top/"
        }
        return mapOf("Referer" to referer)
    }

    /**
     * Builds the URL to load for an embed source. VidSrc supports `startAt`
     * directly in its embed URL; other embed players are seeked from injected
     * page JavaScript once metadata is available.
     */
    fun buildEmbedLoadUrl(embedUrl: String, startPositionMs: Long): String {
        if (startPositionMs <= 0L) return embedUrl
        val host = embedUrl.toHttpUrlOrNull()?.host?.lowercase().orEmpty()
        return if (host.isNotEmpty() && isVidSrcHost(host)) {
            VidSrcApiClient.withStartAt(embedUrl, startPositionMs)
        } else {
            embedUrl
        }
    }

    private fun isMediaOrSubtitleAsset(input: String): Boolean {
        val lower = input.lowercase()
        return lower.endsWith(".m3u8") ||
            lower.endsWith(".ts") ||
            lower.endsWith(".m4s") ||
            lower.endsWith(".mp4") ||
            lower.endsWith(".webm") ||
            lower.endsWith(".vtt") ||
            lower.endsWith(".srt") ||
            lower.endsWith(".ass") ||
            lower.endsWith(".key") ||
            lower.endsWith(".woff2") ||
            lower.contains(".m3u8?") ||
            lower.contains(".mp4?") ||
            lower.contains(".ts?") ||
            lower.contains(".m4s?")
    }

    private fun isScriptPath(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".js") || lower.endsWith(".mjs")
    }

    private fun isVidSrcBlockedScript(path: String): Boolean {
        val lower = path.lowercase()
        if (lower.contains("disable-devtool")) return true
        if (lower.contains("wvdetect")) return true
        if (lower.endsWith("/assets/adcheck.js") || lower.endsWith("/assets/sbx.js")) return true
        // Root-level random-named scripts on VidSrc/player hosts are ad injectors.
        val trimmed = lower.removePrefix("/")
        if (isScriptPath(lower) && !trimmed.contains('/')) return true
        return false
    }

    /** Embed documents loaded by the VidSrc wrapper/player (not arbitrary paths). */
    private fun isVidSrcEmbedDocument(path: String): Boolean {
        val p = path.lowercase()
        return p.startsWith("/embed/movie/") ||
            p.startsWith("/embed/tv/") ||
            p.startsWith("/embed/player/") ||
            p.startsWith("/embed/iframe_player/")
    }

    /**
     * VidSrc's rotating stream pool serves its JSON on /api.php and its
     * per-host segment token on /generate.php. Both must carry a one-time
     * api_token query parameter, so accepting them is narrow and safe.
     */
    private fun isVidSrcStreamApiRequest(path: String, query: String): Boolean {
        val p = path.lowercase()
        val endpoint = p.endsWith("/api.php") ||
            p.endsWith("/generate.php") ||
            p.endsWith("/generate_cast.php")
        return endpoint && query.contains("api_token=", ignoreCase = true)
    }

    private fun isVidSrcPlaylistPath(path: String): Boolean {
        val p = path.lowercase()
        if (p.contains(".m3u8")) return true
        return p.startsWith("/pl/") ||
            p.startsWith("/pla/") ||
            p.startsWith("/plp/") ||
            p.startsWith("/plc/") ||
            p.startsWith("/plac/") ||
            p.startsWith("/pli/") ||
            p.startsWith("/plai/")
    }

    private fun isSniffableVidSrcStream(uri: Uri, path: String): Boolean {
        val lowerUrl = uri.toString().lowercase()
        if (lowerUrl.contains("sample")) return false
        val p = path.lowercase()
        // /plp/ streams wrap each segment in a JPEG container with prepended
        // photo bytes; only the page's JS strip loader can cut them off, so
        // keep those streams in the WebView instead of promoting them.
        if (p.startsWith("/plp/") || p.startsWith("/staticp/")) return false
        if (isVidSrcPlaylistPath(p)) return true
        if ((p.endsWith(".mp4") || p.endsWith(".webm")) && !isVidSrcHost(uri.host.orEmpty())) {
            return true
        }
        return false
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    fun createEmbedPlayerView(
        context: Context,
        embedUrl: String,
        startPositionMs: Long = 0L,
        customHeaders: Map<String, String> = emptyMap(),
        onStreamSniffed: (url: String, referer: String?, isHls: Boolean) -> Unit,
        onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> }
    ): WebView {
        val embedHost = runCatching { Uri.parse(embedUrl).host }.getOrNull()?.lowercase().orEmpty()
        val vidSrcMode = embedHost.isNotEmpty() && isVidSrcHost(embedHost)
        val trustedPlayerHosts = Collections.synchronizedSet(mutableSetOf<String>().apply {
            if (embedHost.isNotBlank()) add(embedHost)
        })
        val trustedDataHosts = Collections.synchronizedSet(mutableSetOf<String>())
        val activeVidSrcReferer = AtomicReference(if (vidSrcMode) "https://$embedHost/" else null)
        val sniffedOnce = AtomicBoolean(false)
        val startSec = String.format(Locale.US, "%.3f", startPositionMs.coerceAtLeast(0L) / 1000.0)

        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.BLACK)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                mediaPlaybackRequiresUserGesture = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                setSupportMultipleWindows(false)
                javaScriptCanOpenWindowsAutomatically = false
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                setGeolocationEnabled(false)
                useWideViewPort = true
                loadWithOverviewMode = true
                if (vidSrcMode) {
                    // Match OkHttp's User-Agent so promoted streams keep any
                    // Cloudflare session issued to the WebView.
                    userAgentString = ZenflixHttpConfig.USER_AGENT
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }

            addJavascriptInterface(EmbedJsBridge(this, onProgress), "ZenflixEmbed")

            // Suppress all JS dialogs, popups, and permission requests from embeds
            webChromeClient = object : WebChromeClient() {
                override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                    result?.confirm()
                    return true
                }

                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message?
                ): Boolean = false

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.deny()
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val req = request ?: return true
                    val uri = req.url
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme != "https") return true
                    val host = uri.host?.lowercase().orEmpty()
                    if (isBlockedHost(host)) return true
                    if (isAllowedPlayerHost(host) || trustedPlayerHosts.contains(host)) return false
                    if (vidSrcMode && !req.isForMainFrame && isVidSrcEmbedDocument(uri.path.orEmpty())) {
                        trustedPlayerHosts.add(host)
                        if (!isVidSrcHost(host)) activeVidSrcReferer.set("https://$host/")
                        return false
                    }
                    // Strict allowlist: never allow top-level navigation to unknown/ad/phishing domains
                    return true
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val req = request ?: return emptyWebResponse()
                    val uri = req.url
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme != "https" && scheme != "http" && scheme != "blob" && scheme != "data") {
                        return emptyWebResponse()
                    }
                    if (scheme == "blob" || scheme == "data") {
                        return null
                    }
                    val host = uri.host?.lowercase().orEmpty()
                    if (isBlockedHost(host)) {
                        return emptyWebResponse()
                    }

                    val path = uri.path.orEmpty()
                    val urlStr = uri.toString()

                    if (vidSrcMode) {
                        if (isVidSrcBlockedScript(path)) {
                            return emptyScriptResponse()
                        }
                        if (path.contains("beacon", ignoreCase = true)) {
                            return emptyWebResponse()
                        }

                        val trustedPlayer = isVidSrcHost(host) || trustedPlayerHosts.contains(host)
                        val trustedData = trustedDataHosts.contains(host)
                        val script = isScriptPath(path)

                        // VidSrc pool API + per-host token endpoint (narrow allow).
                        if (isVidSrcStreamApiRequest(path, uri.query.orEmpty())) {
                            trustedDataHosts.add(host)
                            return null
                        }

                        // Stream manifests/segments and caption files (any host).
                        val playlistPath = isVidSrcPlaylistPath(path)
                        val mediaAsset = isMediaOrSubtitleAsset(urlStr) || isMediaOrSubtitleAsset(path) || playlistPath
                        val sniffable = isSniffableVidSrcStream(uri, path)
                        if (mediaAsset || sniffable) {
                            if (sniffable && sniffedOnce.compareAndSet(false, true)) {
                                val referer = activeVidSrcReferer.get()
                                val isHls = playlistPath || urlStr.contains(".m3u8", ignoreCase = true)
                                post { onStreamSniffed(urlStr, referer, isHls) }
                            }
                            return null
                        }

                        if (trustedPlayer) {
                            return null
                        }
                        if (trustedData) {
                            return if (script) emptyScriptResponse() else null
                        }
                        if (script) {
                            return if (isAllowedAssetHost(host)) null else emptyScriptResponse()
                        }
                        if (isVidSrcEmbedDocument(path)) {
                            // The VidSrc wrapper loads its rotating player host inside an iframe.
                            trustedPlayerHosts.add(host)
                            if (!isVidSrcHost(host)) activeVidSrcReferer.set("https://$host/")
                            return null
                        }
                        if (isAllowedAssetHost(host)) {
                            return null
                        }
                        return emptyWebResponse()
                    }

                    if ((urlStr.contains(".m3u8", ignoreCase = true) || urlStr.contains("/master.m3u8", ignoreCase = true)) &&
                        !urlStr.contains("sample", ignoreCase = true) &&
                        sniffedOnce.compareAndSet(false, true)
                    ) {
                        post { onStreamSniffed(urlStr, null, true) }
                    }

                    // Strict sub-resource filtering: allow verified/initial player domains OR direct video/caption streams
                    val allowed = isAllowedPlayerHost(host) ||
                        trustedPlayerHosts.contains(host) ||
                        isAllowedAssetHost(host) ||
                        isMediaOrSubtitleAsset(urlStr) ||
                        isMediaOrSubtitleAsset(path)
                    if (!allowed) {
                        return emptyWebResponse()
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // Neutralize popup openers and auto-dismiss non-player domain/promo modals
                    val hideVidSrcBar = if (vidSrcMode) {
                        "var vbar = document.getElementById('vs-bar'); if (vbar) vbar.style.display = 'none';"
                    } else {
                        ""
                    }
                    val progressHook = if (vidSrcMode) {
                        """
                        (function() {
                            if (window.__zfProgressHooked) return;
                            window.__zfProgressHooked = true;
                            window.addEventListener('message', function(e) {
                                try {
                                    var d = e && e.data;
                                    if (typeof d === 'string') { d = JSON.parse(d); }
                                    if (!d || d.type !== 'PLAYER_EVENT' || !d.data) return;
                                    if (!window.ZenflixEmbed) return;
                                    var p = Number(d.data.player_progress);
                                    var dur = Number(d.data.player_duration);
                                    if (!isFinite(p) || p < 0) return;
                                    if (!isFinite(dur) || dur < 0) dur = 0;
                                    window.ZenflixEmbed.reportProgress(p, dur);
                                } catch (x) {}
                            });
                        })();
                        """.trimIndent()
                    } else {
                        """
                        (function() {
                            if (window.__zfProgressHooked) return;
                            window.__zfProgressHooked = true;
                            var startSec = $startSec;
                            var didStartSeek = false;
                            function collectVideos(doc, out) {
                                try {
                                    var vids = doc.querySelectorAll('video');
                                    for (var i = 0; i < vids.length; i++) out.push(vids[i]);
                                    var frames = doc.querySelectorAll('iframe');
                                    for (var j = 0; j < frames.length; j++) {
                                        try {
                                            var fd = frames[j].contentDocument;
                                            if (fd) collectVideos(fd, out);
                                        } catch (x) {}
                                    }
                                } catch (x) {}
                            }
                            function findBestVideo() {
                                var vids = [];
                                collectVideos(document, vids);
                                var best = null;
                                for (var i = 0; i < vids.length; i++) {
                                    var v = vids[i];
                                    if (!v) continue;
                                    var d = isFinite(v.duration) ? v.duration : 0;
                                    var bd = best && isFinite(best.duration) ? best.duration : 0;
                                    if (!best || d > bd) best = v;
                                }
                                return best;
                            }
                            function applyStart() {
                                if (didStartSeek || !(startSec > 0)) return;
                                var vids = [];
                                collectVideos(document, vids);
                                for (var i = 0; i < vids.length; i++) {
                                    var v = vids[i];
                                    try {
                                        if (v.readyState >= 1 && isFinite(v.duration)) {
                                            if (startSec > 2 && startSec < v.duration - 2) {
                                                v.currentTime = startSec;
                                            }
                                            didStartSeek = true;
                                            return;
                                        }
                                        if (!v.__zfSeekBound) {
                                            v.__zfSeekBound = true;
                                            v.addEventListener('loadedmetadata', function(ev) {
                                                if (didStartSeek) return;
                                                try {
                                                    var vv = ev.currentTarget;
                                                    if (isFinite(vv.duration) && startSec > 2 && startSec < vv.duration - 2) {
                                                        vv.currentTime = startSec;
                                                    }
                                                    didStartSeek = true;
                                                } catch (x) {}
                                            }, { once: true });
                                        }
                                    } catch (x) {}
                                }
                            }
                            function reportProgress() {
                                try {
                                    if (!window.ZenflixEmbed) return;
                                    if (startSec > 2 && !didStartSeek) return;
                                    var best = findBestVideo();
                                    if (!best || !isFinite(best.currentTime) || best.currentTime < 0) return;
                                    var d = isFinite(best.duration) ? best.duration : 0;
                                    if (d > 0 || best.currentTime > 0) {
                                        window.ZenflixEmbed.reportProgress(best.currentTime, d);
                                    }
                                } catch (x) {}
                            }
                            applyStart();
                            if (window.__zfProgressTimer) { clearInterval(window.__zfProgressTimer); }
                            window.__zfProgressTimer = setInterval(function() {
                                applyStart();
                                reportProgress();
                            }, 1000);
                        })();
                        """.trimIndent()
                    }
                    view?.evaluateJavascript(
                        """
                        (function() {
                            try {
                                window.open = function() { return null; };
                                $hideVidSrcBar
                                if (window.__zfCleanTimer) { clearInterval(window.__zfCleanTimer); }
                                var clean = function() {
                                    var els = document.querySelectorAll('[role="dialog"], .modal, [class*="popup"], [class*="overlay"], [id*="ad"]');
                                    for (var i = 0; i < els.length; i++) {
                                        var txt = (els[i].innerText || '').toLowerCase();
                                        if (txt.indexOf('robot') >= 0 || txt.indexOf('phone number') >= 0 || txt.indexOf('our domains') >= 0 || txt.indexOf('pin code') >= 0) {
                                            els[i].remove();
                                        }
                                    }
                                };
                                clean();
                                window.__zfCleanTimer = setInterval(clean, 600);
                            } catch(e) {}
                        })();
                        """.trimIndent() + "\n" + progressHook,
                        null
                    )
                }
            }

            loadUrl(embedUrl, requestHeadersFor(embedUrl, customHeaders))
        }
    }

    private class EmbedJsBridge(
        private val webView: WebView,
        private val onProgress: (positionMs: Long, durationMs: Long) -> Unit
    ) {
        @JavascriptInterface
        fun reportProgress(positionSeconds: Double, durationSeconds: Double) {
            if (!positionSeconds.isFinite() || !durationSeconds.isFinite()) return
            val posMs = (positionSeconds.coerceAtLeast(0.0) * 1000.0).toLong()
            val durMs = (durationSeconds.coerceAtLeast(0.0) * 1000.0).toLong()
            if (posMs <= 0L && durMs <= 0L) return
            val clampedPos = if (durMs > 0L) posMs.coerceIn(0L, durMs) else posMs
            webView.post { onProgress(clampedPos, durMs) }
        }
    }
}
