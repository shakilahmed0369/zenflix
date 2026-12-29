package com.zenflix.core.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import okio.ByteString.Companion.decodeBase64
import java.io.ByteArrayOutputStream
import java.io.IOException

/**
 * Wraps Media3's upstream DataSource to handle provider-specific playlist & segment quirks:
 * 1. Kwik HLS playlists with implicit AES-128 IVs tied to `segment-<n>-...` filenames.
 * 2. UniqueStream `key.bin` AES-128 keys synthesized locally from `uniquestream:<mediaId>`.
 * 3. Flixcloud XOR-encoded `.m3u8` playlists and PNG/WEBP-wrapped MPEG-TS segments.
 */
@UnstableApi
internal class AnimeStreamDataSource(
    private val upstream: DataSource,
    private val playlistKeyProvider: () -> String?
) : DataSource {

    private var buffered: ByteArray? = null
    private var bufferedPos = 0
    private var bufferedLimit = 0
    private var resolvedUri: Uri? = null
    private var responseHeaders: Map<String, List<String>> = emptyMap()
    private var upstreamOpen = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        buffered = null
        bufferedPos = 0
        bufferedLimit = 0
        resolvedUri = null
        responseHeaders = emptyMap()
        upstreamOpen = false
        runCatching { upstream.close() }

        val path = dataSpec.uri.path.orEmpty()
        val pKey = playlistKeyProvider()

        // 1. UniqueStream local key synthesis
        val usKeyBytes = parseUniqueStreamKey(pKey)
        if (usKeyBytes != null && dataSpec.position == 0L && path.endsWith("key.bin", ignoreCase = true)) {
            resolvedUri = dataSpec.uri
            buffered = usKeyBytes
            bufferedLimit = usKeyBytes.size
            return usKeyBytes.size.toLong()
        }

        val length = upstream.open(dataSpec)
        upstreamOpen = true

        val isPlaylist = dataSpec.position == 0L && path.endsWith(".m3u8", ignoreCase = true)
        val isWrappedSeg = dataSpec.position == 0L &&
            (path.endsWith(".png", ignoreCase = true) || path.endsWith(".webp", ignoreCase = true))

        // 2. Flixcloud encrypted playlist or wrapped segment
        val flixKey = pKey?.takeUnless { ':' in it }?.takeIf { it.isNotBlank() }
        if (flixKey != null && (isPlaylist || isWrappedSeg)) {
            val limit = if (isPlaylist) MAX_PLAYLIST_BYTES else MAX_SEGMENT_BYTES
            val raw = readBounded(length, limit)
            resolvedUri = upstream.uri
            responseHeaders = upstream.responseHeaders
            upstreamOpen = false
            runCatching { upstream.close() }

            if (isPlaylist) {
                val decoded = decodeFlixcloudPlaylist(raw, flixKey) ?: raw
                buffered = decoded
                bufferedLimit = decoded.size
                return decoded.size.toLong()
            } else {
                val offset = unwrapFlixcloudSegmentInPlace(raw) ?: 0
                buffered = raw
                bufferedPos = offset
                bufferedLimit = raw.size
                return (bufferedLimit - bufferedPos).toLong()
            }
        }

        // 3. Kwik implicit AES-128 IV playlist rewrite
        val host = dataSpec.uri.host.orEmpty()
        val isKwikPlaylist = isPlaylist && (
            host.contains("kwik", ignoreCase = true) ||
                host.startsWith("vault-", ignoreCase = true) ||
                path.endsWith("uwu.m3u8", ignoreCase = true)
            )
        if (isKwikPlaylist) {
            val raw = readBounded(length, MAX_PLAYLIST_BYTES)
            val text = raw.toString(Charsets.UTF_8)
            val rewritten = rewriteKwikPlaylistIvs(text)?.toByteArray(Charsets.UTF_8)
            resolvedUri = upstream.uri
            responseHeaders = upstream.responseHeaders
            upstreamOpen = false
            runCatching { upstream.close() }

            val out = rewritten ?: raw
            buffered = out
            bufferedLimit = out.size
            return out.size.toLong()
        }

        return length
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val data = buffered ?: return upstream.read(buffer, offset, length)
        if (bufferedPos >= bufferedLimit) return C.RESULT_END_OF_INPUT
        val count = minOf(length, bufferedLimit - bufferedPos)
        data.copyInto(buffer, offset, bufferedPos, bufferedPos + count)
        bufferedPos += count
        return count
    }

    override fun getUri(): Uri? = resolvedUri ?: upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        if (responseHeaders.isNotEmpty()) responseHeaders else upstream.responseHeaders

    override fun close() {
        buffered = null
        bufferedPos = 0
        bufferedLimit = 0
        resolvedUri = null
        responseHeaders = emptyMap()
        if (upstreamOpen) {
            upstreamOpen = false
            runCatching { upstream.close() }
        }
    }

    private fun readBounded(reportedLength: Long, maxBytes: Int): ByteArray {
        if (reportedLength > maxBytes) throw IOException("Response exceeds $maxBytes bytes")
        val out = ByteArrayOutputStream(32 * 1024)
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val read = upstream.read(chunk, 0, chunk.size)
            if (read == C.RESULT_END_OF_INPUT) break
            if (read > 0) {
                if (out.size() + read > maxBytes) throw IOException("Response exceeds $maxBytes bytes")
                out.write(chunk, 0, read)
            }
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_PLAYLIST_BYTES = 2 * 1024 * 1024
        private const val MAX_SEGMENT_BYTES = 24 * 1024 * 1024
        private const val KEY_TAG = "#EXT-X-KEY:"
        private val KWIK_SEGMENT_REGEX = Regex("""segment-(\d+)-[^/\s]+\.(?:ts|jpg|jpeg|webp|png)""", RegexOption.IGNORE_CASE)
        private val FLIX_MASK = byteArrayOf(
            157.toByte(), 42, 241.toByte(), 71, 179.toByte(), 142.toByte(), 92, 112,
            166.toByte(), 25, 228.toByte(), 59, 216.toByte(), 98, 15, 197.toByte()
        )

        internal fun parseUniqueStreamKey(playlistKey: String?): ByteArray? {
            val mediaId = playlistKey?.takeIf { it.startsWith("uniquestream:") }
                ?.removePrefix("uniquestream:") ?: return null
            if (mediaId.length != 32) return null
            return runCatching {
                ByteArray(16) { idx -> mediaId.substring(idx * 2, idx * 2 + 2).toInt(16).toByte() }
            }.getOrNull()
        }

        internal fun rewriteKwikPlaylistIvs(playlist: String): String? {
            if (!playlist.startsWith("#EXTM3U")) return null
            val lines = playlist.split("\n")
            val keyLine = lines.map(String::trim).firstOrNull { it.startsWith(KEY_TAG) } ?: return null
            if (!keyLine.contains("METHOD=AES-128", ignoreCase = true)) return null
            if (keyLine.contains(",IV=", ignoreCase = true)) return null

            val sequences = HashMap<Int, Long>()
            lines.forEachIndexed { idx, line ->
                val uri = line.trim()
                if (uri.isEmpty() || uri.startsWith("#")) return@forEachIndexed
                val seq = KWIK_SEGMENT_REGEX.find(uri)?.groupValues?.get(1)?.toLongOrNull() ?: return null
                sequences[idx] = seq
            }
            if (sequences.isEmpty()) return null
            val eol = if (playlist.contains("\r\n")) "\r\n" else "\n"
            return lines.mapIndexed { idx, line ->
                val seq = sequences[idx] ?: return@mapIndexed line
                "$keyLine,IV=0x${seq.toString(16).padStart(32, '0')}$eol$line"
            }.joinToString("\n")
        }

        internal fun decodeFlixcloudPlaylist(payload: ByteArray, keyBase64: String): ByteArray? {
            val encoded = payload.toString(Charsets.UTF_8).trim()
            if (encoded.startsWith("#EXTM3U")) return null
            return runCatching {
                val key = keyBase64.decodeBase64()?.toByteArray() ?: return null
                if (key.isEmpty()) return null
                val enc = encoded.decodeBase64()?.toByteArray() ?: return null
                ByteArray(enc.size) { i -> (enc[i].toInt() xor key[i % key.size].toInt()).toByte() }
                    .takeIf { it.toString(Charsets.UTF_8).startsWith("#EXTM3U") }
            }.getOrNull()
        }

        private fun unwrapFlixcloudSegmentInPlace(payload: ByteArray): Int? {
            val headerSize = when {
                payload.size >= 12 && payload[0] == 'R'.code.toByte() && payload[1] == 'I'.code.toByte() &&
                    payload[8] == 'W'.code.toByte() && payload[9] == 'E'.code.toByte() -> 12
                payload.size >= 8 && payload[0] == 0x89.toByte() && payload[1] == 0x50.toByte() -> 8
                else -> return null
            }
            if (payload.size == headerSize) return headerSize
            if ((payload[headerSize].toInt() and 0xff) == 0x47) return headerSize
            for (i in headerSize until payload.size) {
                payload[i] = (payload[i].toInt() xor FLIX_MASK[(i - headerSize) and 15].toInt()).toByte()
            }
            if ((payload[headerSize].toInt() and 0xff) == 0x47) return headerSize
            for (i in headerSize until payload.size) {
                payload[i] = (payload[i].toInt() xor FLIX_MASK[(i - headerSize) and 15].toInt()).toByte()
            }
            return null
        }
    }
}
