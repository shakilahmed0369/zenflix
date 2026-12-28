package com.zenflix.core.player

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream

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
        "rentasolarpanel.top"
    )

    private val knownAdOrScamHosts = setOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adservice.google.com", "popads.net", "popcash.net", "propellerads.com",
        "adsterra.com", "exoclick.com", "juicyads.net", "trafficjunky.net",
        "cloudflareinsights.com", "mc.yandex.ru", "histats.com", "onclicka.com",
        "monetag.com", "acscdn.com", "profiton.net", "profitablecpmrate.com",
        "realsrv.com", "tsyndicate.com", "chaturbate.com", "pushance.com"
    )

    private fun emptyWebResponse(): WebResourceResponse =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))

    private fun isAllowedPlayerHost(host: String): Boolean =
        allowedPlayerDomains.any { host == it || host.endsWith(".$it") }

    private fun isMediaOrSubtitleAsset(urlPath: String): Boolean {
        val lower = urlPath.lowercase()
        return lower.endsWith(".m3u8") ||
            lower.endsWith(".ts") ||
            lower.endsWith(".m4s") ||
            lower.endsWith(".mp4") ||
            lower.endsWith(".webm") ||
            lower.endsWith(".vtt") ||
            lower.endsWith(".srt") ||
            lower.endsWith(".key") ||
            lower.endsWith(".woff2") ||
            lower.contains(".m3u8?") ||
            lower.contains(".mp4?") ||
            lower.contains(".ts?") ||
            lower.contains(".m4s?")
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun createEmbedPlayerView(
        context: Context,
        embedUrl: String,
        onStreamSniffed: (String) -> Unit
    ): WebView {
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
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }
            }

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
                    val uri = request?.url ?: return true
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme != "https") return true
                    val host = uri.host?.lowercase().orEmpty()
                    // Strict allowlist: never allow top-level navigation to unknown/ad/phishing domains
                    return !isAllowedPlayerHost(host)
                }

                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val uri = request?.url ?: return emptyWebResponse()
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    if (scheme != "https" && scheme != "http" && scheme != "blob" && scheme != "data") {
                        return emptyWebResponse()
                    }
                    val host = uri.host?.lowercase().orEmpty()
                    if (knownAdOrScamHosts.any { host == it || host.endsWith(".$it") }) {
                        return emptyWebResponse()
                    }

                    val urlStr = uri.toString()
                    if ((urlStr.contains(".m3u8", ignoreCase = true) || urlStr.contains("/master.m3u8", ignoreCase = true)) &&
                        !urlStr.contains("sample", ignoreCase = true)
                    ) {
                        post { onStreamSniffed(urlStr) }
                    }

                    // Strict sub-resource filtering: only allow verified player domains OR direct video/caption streams
                    val path = uri.path.orEmpty()
                    val allowed = isAllowedPlayerHost(host) || isMediaOrSubtitleAsset(urlStr) || isMediaOrSubtitleAsset(path)
                    if (!allowed) {
                        return emptyWebResponse()
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    // Neutralize popup openers and auto-dismiss non-player domain/promo modals
                    view?.evaluateJavascript(
                        """
                        (function() {
                            try {
                                window.open = function() { return null; };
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
                        """.trimIndent(),
                        null
                    )
                }
            }

            loadUrl(embedUrl, mapOf("Referer" to "https://embed.beamcube.top/"))
        }
    }
}
