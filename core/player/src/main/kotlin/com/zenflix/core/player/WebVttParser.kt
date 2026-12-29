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
    private val assOverrideRegex = Regex("""\{[^}]*\}""")
    private val assTimeRegex = Regex("""(\d+):(\d{2}):(\d{2})[.,](\d{2})""")

    suspend fun fetchAndParse(
        okHttp: OkHttpClient,
        url: String,
        headers: Map<String, String> = emptyMap()
    ): List<SubtitleCue> = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val raw = okHttp.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext emptyList()
            resp.body?.string().orEmpty()
        }
        parse(raw)
    }

    fun parse(content: String): List<SubtitleCue> {
        if (content.isBlank()) return emptyList()
        if (content.contains("[Script Info]", ignoreCase = true) ||
            content.contains("[Events]", ignoreCase = true) ||
            content.lineSequence().any { it.trimStart().startsWith("Dialogue:", ignoreCase = true) }
        ) {
            val assCues = parseAss(content)
            if (assCues.isNotEmpty()) return assCues
        }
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

    private fun parseAss(content: String): List<SubtitleCue> {
        val lines = content.replace("\r\n", "\n").replace("\r", "\n").lines()
        var startCol = 1
        var endCol = 2
        var textCol = 9
        var formatCount = 10
        val cues = ArrayList<SubtitleCue>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                if (cols.isNotEmpty()) {
                    formatCount = cols.size
                    cols.indexOf("start").takeIf { it >= 0 }?.let { startCol = it }
                    cols.indexOf("end").takeIf { it >= 0 }?.let { endCol = it }
                    cols.indexOf("text").takeIf { it >= 0 }?.let { textCol = it }
                }
            } else if (line.startsWith("Dialogue:", ignoreCase = true)) {
                val payload = line.substringAfter(':').trimStart()
                val parts = payload.split(',', limit = formatCount)
                if (parts.size <= maxOf(startCol, endCol, textCol)) continue
                val startMs = parseAssTime(parts[startCol].trim()) ?: continue
                val endMs = parseAssTime(parts[endCol].trim()) ?: continue
                if (endMs <= startMs) continue
                val rawText = parts[textCol]
                val cleaned = rawText
                    .replace(assOverrideRegex, "")
                    .replace("\\N", "\n")
                    .replace("\\n", "\n")
                    .replace("\\h", " ")
                    .trim()
                if (cleaned.isNotEmpty()) {
                    cues.add(SubtitleCue(startMs, endMs, cleaned))
                }
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseAssTime(value: String): Long? {
        val m = assTimeRegex.find(value) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: return null
        val min = m.groupValues[2].toLongOrNull() ?: return null
        val sec = m.groupValues[3].toLongOrNull() ?: return null
        val cs = m.groupValues[4].toLongOrNull() ?: return null
        return ((h * 3600L) + (min * 60L) + sec) * 1000L + (cs * 10L)
    }

    fun findActiveCue(cues: List<SubtitleCue>, positionMs: Long, delayMs: Long): String {
        if (cues.isEmpty()) return ""
        val adjusted = positionMs - delayMs
        if (adjusted < 0L) return ""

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
