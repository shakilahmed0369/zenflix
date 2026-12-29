package com.zenflix.core.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Holds request context for a native stream that needs specific request headers
 * (such as Referer, Origin, or custom CDN headers) or stream token propagation
 * across Media3 playlist and segment fetches.
 */
object PlaybackRequestContext {

    data class MediaSession(
        val host: String,
        val referer: String?,
        val tokenParam: String?,
        val tokenValue: String?,
        val extraHeaders: Map<String, String> = emptyMap(),
        val noDefaultReferer: Boolean = false
    )

    @Volatile
    private var activeSession: MediaSession? = null

    fun current(): MediaSession? = activeSession

    fun activate(
        url: String,
        referer: String?,
        propagateToken: Boolean,
        extraHeaders: Map<String, String> = emptyMap(),
        noDefaultReferer: Boolean = false
    ) {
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
        val resolvedReferer = referer ?: extraHeaders.entries
            .firstOrNull { it.key.equals("Referer", ignoreCase = true) }
            ?.value
        val filteredExtras = extraHeaders.filterKeys { !it.equals("Referer", ignoreCase = true) }
        activeSession = MediaSession(
            host = parsed.host.lowercase(),
            referer = resolvedReferer,
            tokenParam = tokenParam,
            tokenValue = tokenValue,
            extraHeaders = filteredExtras,
            noDefaultReferer = noDefaultReferer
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
