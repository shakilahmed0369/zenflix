package com.zenflix.core.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object WebVttParser {

    private val timeLineRegex = Regex(
        """(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(?:(\d{1,2}):)?(\d{2}):(\d{2})[.,](\d{3})"""
    )
    private val htmlTagRegex = Regex("""<[^>]+>""")

    suspend fun fetchAndParse(okHttp: OkHttpClient, url: String): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).build()
        val raw = okHttp.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext emptyList()
            resp.body?.string().orEmpty()
        }
        parse(raw)
    }

    fun parse(content: String): List<SubtitleCue> {
        if (content.isBlank()) return emptyList()
        val lines = content.replace("\r\n", "\n").replace("\r", "\n").lines()
        val cues = ArrayList<SubtitleCue>(lines.size / 3)
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val match = timeLineRegex.find(line)
            if (match != null) {
                val startMs = toMillis(
                    match.groupValues[1],
                    match.groupValues[2],
                    match.groupValues[3],
                    match.groupValues[4]
                )
                val endMs = toMillis(
                    match.groupValues[5],
                    match.groupValues[6],
                    match.groupValues[7],
                    match.groupValues[8]
                )
                i++
                val textBuilder = StringBuilder()
                while (i < lines.size && lines[i].isNotBlank()) {
                    val cleaned = lines[i]
                        .replace(htmlTagRegex, "")
                        .trim()
                    if (cleaned.isNotEmpty()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append('\n')
                        textBuilder.append(cleaned)
                    }
                    i++
                }
                val finalText = textBuilder.toString()
                if (finalText.isNotEmpty() && endMs > startMs) {
                    cues.add(SubtitleCue(startMs, endMs, finalText))
                }
            } else {
                i++
            }
        }
        return cues.sortedBy { it.startMs }
    }

    fun findActiveCue(cues: List<SubtitleCue>, positionMs: Long, delayMs: Long): String {
        if (cues.isEmpty()) return ""
        val adjusted = positionMs - delayMs
        if (adjusted < 0L) return ""

        // Binary search for candidate cue
        var low = 0
        var high = cues.lastIndex
        var candidate = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (cues[mid].startMs <= adjusted) {
                candidate = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        if (candidate < 0) return ""

        // Check nearby overlapping cues too
        val matches = mutableListOf<String>()
        var idx = candidate
        while (idx >= 0 && candidate - idx <= 4) {
            val cue = cues[idx]
            if (adjusted in cue.startMs..cue.endMs) {
                matches.add(0, cue.text)
            }
            if (cue.endMs < adjusted - 10_000L) break
            idx--
        }
        return matches.joinToString("\n")
    }

    private fun toMillis(hStr: String, mStr: String, sStr: String, msStr: String): Long {
        val h = hStr.toLongOrNull() ?: 0L
        val m = mStr.toLongOrNull() ?: 0L
        val s = sStr.toLongOrNull() ?: 0L
        val ms = msStr.toLongOrNull() ?: 0L
        return ((h * 3600L) + (m * 60L) + s) * 1000L + ms
    }
}
