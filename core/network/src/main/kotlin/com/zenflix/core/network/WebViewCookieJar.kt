package com.zenflix.core.network

import android.webkit.CookieManager
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.util.concurrent.ConcurrentHashMap

/**
 * Bridges cookies between Android's WebView cookie store and OkHttp.
 *
 * Embed players (such as VidSrc's rotating stream hosts) often hand out a
 * Cloudflare clearance cookie inside the WebView before the HLS manifest can be
 * fetched natively. Reading the WebView cookie jar here lets ExoPlayer reuse
 * that same session when a sniffed stream is promoted. Cookies set on native
 * OkHttp responses are also kept in memory and forwarded back to WebView.
 */
class WebViewCookieJar : CookieJar {

    private val memoryCookies = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        val host = url.host.lowercase()
        val stored = memoryCookies.computeIfAbsent(host) { mutableListOf() }
        synchronized(stored) {
            for (cookie in cookies) {
                stored.removeAll { it.name == cookie.name && it.path == cookie.path }
                if (cookie.expiresAt > System.currentTimeMillis()) {
                    stored.add(cookie)
                }
            }
        }
        val manager = webViewCookieManagerOrNull() ?: return
        for (cookie in cookies) {
            runCatching { manager.setCookie(url.toString(), cookie.toString()) }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val result = LinkedHashMap<String, Cookie>()

        // Keep anything OkHttp itself received (in case WebView rejected it).
        val host = url.host.lowercase()
        val stored = memoryCookies[host]
        if (stored != null) {
            val now = System.currentTimeMillis()
            synchronized(stored) {
                stored.removeAll { it.expiresAt <= now }
                for (cookie in stored) {
                    if (cookie.matches(url)) result[cookie.name] = cookie
                }
            }
        }

        // WebView's cookie jar reflects the browser session that solved any
        // interstitial/challenge before the stream was sniffed.
        val manager = webViewCookieManagerOrNull() ?: return result.values.toList()
        val header = runCatching { manager.getCookie(url.toString()) }.getOrNull()
        if (!header.isNullOrBlank()) {
            for (raw in header.split(';')) {
                val part = raw.trim()
                val sep = part.indexOf('=')
                if (sep <= 0) continue
                val name = part.substring(0, sep).trim()
                val value = part.substring(sep + 1).trim()
                if (name.isEmpty()) continue
                runCatching {
                    Cookie.Builder()
                        .name(name)
                        .value(value)
                        .domain(url.host)
                        .path("/")
                        .build()
                }.getOrNull()?.let { result[name] = it }
            }
        }
        return result.values.toList()
    }

    private fun webViewCookieManagerOrNull(): CookieManager? =
        runCatching { CookieManager.getInstance() }.getOrNull()
}
