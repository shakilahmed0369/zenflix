package com.zenflix.core.network

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VidSrcApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var client: VidSrcApiClient
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
        client = VidSrcApiClient(OkHttpClient(), json)
        client.baseUrl = server.url("/").toString().trimEnd('/')
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `parses movie info and sends expected path`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {"status_code":200,"type":"movie","imdb_id":"tt1300854","tmdb_id":"68721",
                 "title":"Iron Man 3","year":2013,"quality":"1080p","poster":"https://image.tmdb.org/p.jpg",
                 "imdb_rating":7.1,"embed_url":"https://vidsrc.sh/embed/movie/tt1300854"}
                """.trimIndent()
            )
        )
        val info = client.getMovieInfo("tt1300854")
        assertNotNull(info)
        assertEquals("Iron Man 3", info!!.title)
        assertEquals("1080p", info.quality)
        assertEquals("tt1300854", info.imdbId)
        val recorded = server.takeRequest()
        assertEquals("/info/movie/tt1300854.json", recorded.path)
        assertEquals("${client.baseUrl}/", recorded.getHeader("Referer"))
    }

    @Test
    fun `parses episode info with season and episode path`() = runTest {
        server.enqueue(
            MockResponse().setBody(
                """
                {"status_code":200,"type":"episode","imdb_id":"tt0944947","show_title":"Game of Thrones",
                 "year":2011,"season":1,"episode":1,"quality":"1080p","imdb_rating":9.2}
                """.trimIndent()
            )
        )
        val info = client.getEpisodeInfo("tt0944947", 1, 1)
        assertNotNull(info)
        assertEquals("Game of Thrones", info!!.showTitle)
        assertEquals(1, info.season)
        assertEquals(1, info.episode)
        assertEquals("/info/tv/tt0944947/1/1.json", server.takeRequest().path)
    }

    @Test
    fun `returns null for unavailable title 404`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"status_code":404,"error":"not found"}"""))
        assertNull(client.getMovieInfo("tt0000000"))
    }

    @Test
    fun `rejects non-http ids such as anime al ids`() {
        assertTrue(VidSrcApiClient.supportsId("tt1300854"))
        assertTrue(VidSrcApiClient.supportsId("68721"))
        assertFalse(VidSrcApiClient.supportsId("al12345"))
        assertFalse(VidSrcApiClient.supportsId("kitsu:123"))
    }

    @Test
    fun `builds embed urls with subtitle and tv autonext params`() {
        val base = client.baseUrl
        val movie = client.buildMovieEmbedUrl("tt1300854", defaultSubtitleLang = "en")
        assertEquals("$base/embed/movie/tt1300854?ds_lang=en", movie)

        val tv = client.buildTvEmbedUrl("tt0944947", season = 1, episode = 2, autoNext = true, defaultSubtitleLang = "en")
        assertEquals(
            "$base/embed/tv/tt0944947/1/2?autonext=1&ds_lang=en",
            tv
        )

        val bareShow = client.buildTvEmbedUrl("tt0944947", autoNext = false)
        assertEquals("$base/embed/tv/tt0944947", bareShow)

        val bareShowAutoNext = client.buildTvEmbedUrl("tt0944947")
        assertEquals("$base/embed/tv/tt0944947?autonext=1", bareShowAutoNext)

        val noSubs = client.buildMovieEmbedUrl("tt1300854", defaultSubtitleLang = "off")
        assertEquals("$base/embed/movie/tt1300854", noSubs)
    }

    @Test
    fun `withStartAt appends or replaces startAt seconds while preserving other params`() {
        assertEquals(
            "https://vidsrc.sh/embed/movie/tt1300854?ds_lang=en&startAt=120",
            VidSrcApiClient.withStartAt(
                "https://vidsrc.sh/embed/movie/tt1300854?ds_lang=en",
                120_400L
            )
        )
        assertEquals(
            "https://vidsrc.sh/embed/tv/tt0944947/1/2?autonext=1&startAt=754",
            VidSrcApiClient.withStartAt(
                "https://vidsrc.sh/embed/tv/tt0944947/1/2?startAt=10&autonext=1",
                754_200L
            )
        )
        val unchanged = "https://vidsrc.sh/embed/movie/tt1300854"
        assertEquals(unchanged, VidSrcApiClient.withStartAt(unchanged, 0L))
        assertEquals(unchanged, VidSrcApiClient.withStartAt(unchanged, 400L))
    }

    @Test
    fun `playback request context appends token only for session host`() {
        PlaybackRequestContext.activate(
            url = "https://stream.example/plac/abc/master.m3u8?token=xyz",
            referer = "https://player.example/",
            propagateToken = true
        )
        val subUrl = "https://stream.example/plac/abc/seg-1.ts".toHttpUrl()
        val rewritten = PlaybackRequestContext.applyToken(subUrl)
        assertEquals("xyz", rewritten.queryParameter("token"))
        assertEquals(
            "https://stream.example/plac/abc/seg-1.ts?token=xyz",
            PlaybackRequestContext.applyToken(rewritten).toString()
        )
        val otherHost = PlaybackRequestContext.applyToken("https://cdn.example/seg.ts".toHttpUrl())
        assertNull(otherHost.queryParameter("token"))
        assertEquals("https://player.example/", PlaybackRequestContext.current()?.referer)
        PlaybackRequestContext.clear()
        assertNull(PlaybackRequestContext.current())
        assertNull(PlaybackRequestContext.applyToken(subUrl).queryParameter("token"))
    }
}
