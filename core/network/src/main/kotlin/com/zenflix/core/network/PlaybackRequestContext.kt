package com.zenflix.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Holds request context for a sniffed native stream that originated from an
 * embedded web player.
 *
 * Some embed players (VidSrc) issue short-lived host/IP-bound stream tokens and
 * stamp them onto every playlist/segment request from JavaScript. When a stream
 * is promoted to native Media3 playback there is no JS layer left to stamp the
 * token, so the OkHttp interceptor appends the token and sends the player page
 * as Referer for requests to the stream host.
 */
object PlaybackRequestContext {

    data class MediaSession(
        val host: String,
        val referer: String?,
        val tokenParam: String?,
        val tokenValue: String?
    )

    @Volatile
    private var activeSession: MediaSession? = null

    fun current(): MediaSession? = activeSession

    fun activate(url: String, referer: String?, propagateToken: Boolean) {
        val parsed = url.toHttpUrlOrNull()
        if (parsed == null) {
            clear()
            return
        }
        val tokenParam = if (propagateToken) {
            parsed.queryParameterNames.firstOrNull { name ->
                name.equals("token", ignoreCase = true) || name.equals("cast_token", ignoreCase = true)
            }
        } else {
            null
        }
        val tokenValue = tokenParam?.let { parsed.queryParameter(it) }
        activeSession = MediaSession(
            host = parsed.host.lowercase(),
            referer = referer,
            tokenParam = tokenParam,
            tokenValue = tokenValue
        )
    }

    fun clear() {
        activeSession = null
    }

    /**
     * Returns [url] with the active stream token appended when the URL targets
     * the active stream host and does not already carry the token.
     */
    fun applyToken(url: HttpUrl): HttpUrl {
        val session = activeSession ?: return url
        if (!url.host.equals(session.host, ignoreCase = true)) return url
        val name = session.tokenParam ?: return url
        val value = session.tokenValue ?: return url
        if (url.queryParameter(name) != null) return url
        return url.newBuilder().addQueryParameter(name, value).build()
    }
}
