package com.zenflix.core.network

import com.zenflix.core.network.anime.AnimeText
import com.zenflix.core.network.anime.JsPackerUnpacker
import com.zenflix.core.network.anime.MiruroCatalogService
import com.zenflix.core.network.anime.OnePaceProvider
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class AnimeProvidersTest {

    @After
    fun tearDown() {
        PlaybackRequestContext.clear()
    }

    @Test
    fun miruroDecodeCatalogBytesRoundTripsXorGzipPayload() {
        val service = MiruroCatalogService(OkHttpClient(), Json { ignoreUnknownKeys = true })
        val original = """{"streams":[{"url":"https://cdn.example.com/master.m3u8"}]}"""
        val gzipped = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gz -> gz.write(original.toByteArray(Charsets.UTF_8)) }
            baos.toByteArray()
        }
        val key = "miruro/catalog".toByteArray(Charsets.US_ASCII)
        val masked = ByteArray(gzipped.size) { i -> (gzipped[i].toInt() xor key[i % key.size].toInt()).toByte() }

        val decoded = service.decodeCatalogBytes(masked)
        assertEquals(original, decoded)
    }

    @Test
    fun jsPackerUnpackerExtractsPackedPlaylistScript() {
        val packed = "eval(function(p,a,c,k,e,d){while(c--)if(k[c])p=p.replace(new RegExp('\\\\b'+c.toString(a)+'\\\\b','g'),k[c]);return p}('0 1=\"2://3.4/5.6\";',7,7,'var|file|https|cdn|example|video|m3u8'.split('|'),0,{}))"
        assertTrue(JsPackerUnpacker.detect(packed))
        val unpacked = JsPackerUnpacker.unpackAll(packed).orEmpty()
        assertTrue(unpacked.contains("https://cdn.example/video.m3u8"))
    }

    @Test
    fun animeTextParsesSeasonsAndScoresTitlesAccurately() {
        assertEquals(2, AnimeText.seasonNumber("Attack on Titan Season 2"))
        assertEquals(3, AnimeText.seasonNumber("Mob Psycho 100 III"))
        assertEquals(2, AnimeText.seasonNumber("Jujutsu Kaisen 2nd Season"))
        assertNull(AnimeText.seasonNumber("Mob Psycho 100"))
        assertEquals("Jujutsu Kaisen", AnimeText.baseSeriesTitle("Jujutsu Kaisen 2nd Season"))

        val exact = AnimeText.titleSelectionScore("Solo Leveling", "Solo Leveling")
        val sequel = AnimeText.titleSelectionScore("Solo Leveling", "Solo Leveling Season 2: Arise from the Shadow")
        assertTrue(exact > sequel)
        assertEquals("es", AnimeText.normalizeLang("Spanish (Latin America)"))
        assertEquals("hi", AnimeText.normalizeLang("Hindi"))
    }

    @Test
    fun playbackRequestContextTracksExtraHeadersAndNoDefaultReferer() {
        PlaybackRequestContext.activate(
            url = "https://cdn.kwik.cx/stream/uwu.m3u8?token=abc123",
            referer = null,
            propagateToken = true,
            extraHeaders = mapOf("Origin" to "https://kwik.cx", "X-Custom" to "1"),
            noDefaultReferer = true
        )
        val session = PlaybackRequestContext.current()
        assertEquals("cdn.kwik.cx", session?.host)
        assertNull(session?.referer)
        assertTrue(session?.noDefaultReferer == true)
        assertEquals("https://kwik.cx", session?.extraHeaders?.get("Origin"))
        assertEquals("abc123", session?.tokenValue)

        PlaybackRequestContext.clear()
        assertNull(PlaybackRequestContext.current())
        assertFalse(session?.extraHeaders.isNullOrEmpty())
    }

    @Test
    fun onePaceParseTimelineHandlesNextFlightHtmlAndRawRsc() {
        val provider = OnePaceProvider(OkHttpClient(), Json { ignoreUnknownKeys = true })
        val sampleRscLine = """c:["$","div",null,{"segments":[{"slug":"romance-dawn","title":"Romance Dawn","special":false,"parts":[{"part":1,"title":"Episode 1","description":"Luffy sets out","fileGroups":[{"sub":"en","dub":"ja","items":[{"href":"/go/romance-dawn-01?lang=en&type=sub&res=1080","resolution":1080}]}]}]}]}]"""
        val rawParsed = provider.parseTimeline(sampleRscLine)
        assertEquals(1, rawParsed.size)
        assertEquals("Romance Dawn 01: Episode 1", rawParsed[0].title)
        assertEquals("/go/romance-dawn-01?lang=en&type=sub&res=1080", rawParsed[0].groups[0].files[0].href)

        val escaped = sampleRscLine.replace("\\", "\\\\").replace("\"", "\\\"")
        val html = """<html><script>self.__next_f.push([1,"$escaped\n"])</script></html>"""
        val htmlParsed = provider.parseTimeline(html)
        assertEquals(1, htmlParsed.size)
        assertEquals("Romance Dawn 01: Episode 1", htmlParsed[0].title)
        assertEquals(1080, htmlParsed[0].groups[0].files[0].resolution)
    }
}
