package com.zenflix.core.network

import com.zenflix.core.model.TitleDataJson
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiParsingTest {

    private lateinit var server: MockWebServer
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    @Test
    fun `parses movie and anime TitleDataJson with mixed a field types`() {
        val movieJson = """
            {"id":"tt0137523","row":{"id":"tt0137523","t":"Fight Club","k":0,"y":1999,"m":139,"r":8.8,"l":{"b":"l/tt0137523.a4ae30","w":[200,400],"j":400,"r":0.6651,"a":1},"uhd":1},"deep":"1a0b04","story":"Soap maker.","seasons":[],"has":{"on":1,"h":2160,"w":3840,"x":1},"dl":{"at":"movies/Fight Club (1999)"}}
        """.trimIndent()
        val animeJson = """
            {"id":"al21","row":{"id":"al21","t":"One Piece","k":1,"y":1999,"m":24,"s":1,"n":1180,"r":8.72,"w":{"x":"tm","u":"/v38qp4.jpg","w":[300,780,1280],"j":1280,"a":"w"},"anime":1},"deep":"190c02","story":"Pirate King.","seasons":[{"n":1,"eps":[{"n":1,"id":"al21:1:1","t":"Episode 1"}]}]}
        """.trimIndent()

        val movie = json.decodeFromString(TitleDataJson.serializer(), movieJson)
        val anime = json.decodeFromString(TitleDataJson.serializer(), animeJson)

        assertEquals("Fight Club", movie.row.title)
        assertTrue(movie.row.isUhd)
        assertEquals("movies/Fight Club (1999)", movie.dl?.at)

        assertEquals("One Piece", anime.row.title)
        assertTrue(anime.row.isAnime)
        assertEquals("w", anime.row.backdrop?.assetKind)
        assertEquals(1, anime.seasons.first().eps.first().number)
    }

    @Test
    fun `parses direct files directory with multi-audio dub tags`() {
        val html = """
            <html><body><table>
            <tr><td><a href="../">../</a></td></tr>
            <tr><td><a href="/movies/Fight%20Club/Fight.Club.1999.1080p.UHD.BluRay.Hindi.DDP.2.0.English.DD.5.1.x265.mkv">Fight.Club.1999.1080p.UHD.BluRay.Hindi.DDP.2.0.English.DD.5.1.x265.mkv</a></td><td>4.2 GB</td></tr>
            <tr><td><a href="/movies/Fight%20Club/Fight.Club.1999.2160p.REMUX.ENG.ITA.RUS.mkv">Fight.Club.1999.2160p.REMUX.ENG.ITA.RUS.mkv</a></td><td>32.1 GB</td></tr>
            <tr><td><a href="https://discord.gg/test">Join our Discord</a></td></tr>
            </table></body></html>
        """.trimIndent()

        val entries = HtmlCatalogParser.parseFilesDirectory("https://fli.cx/api/files?id=tt0137523", html)
        assertEquals(2, entries.size)
        assertEquals("1080P", entries[0].resolution)
        assertTrue(entries[0].audioTags.containsAll(listOf("HINDI", "ENGLISH")))
        assertEquals("2160P", entries[1].resolution)
        assertTrue(entries[1].audioTags.containsAll(listOf("ENG", "ITA", "RUS")))
    }

    @Test
    fun `parses home HTML and extracts rails and site config`() {
        val html = """
            <!doctype html><html><body>
            <section class="hero"><h2 class="hero__title"><a href="/title/tt0137523/">Fight Club</a></h2></section>
            <section class="rail"><h2 class="h2" id="r-trending">Trending now</h2><article class="card" data-id="tt0137523"></article><article class="card" data-id="tt0903747"></article></section>
            <a href="/genre/action/">Action</a>
            <script type="application/json" id="site">{"index":"/data/index.abc.json","names":"/data/names.xyz.json"}</script>
            </body></html>
        """.trimIndent()

        val cfg = HtmlCatalogParser.parseSiteConfig(html)
        assertEquals("/data/index.abc.json", cfg.indexPath)
        assertEquals("/data/names.xyz.json", cfg.namesPath)

        val (feed, ids) = HtmlCatalogParser.parseHomeFeed(html)
        assertEquals(1, feed.heroItems.size)
        assertEquals(1, feed.rails.size)
        assertEquals("Trending now", feed.rails[0].title)
        assertEquals(listOf("tt0137523", "tt0903747"), ids)
        assertEquals(listOf("Action"), feed.genres)
    }

    @Test
    fun `mockwebserver roundtrip test for subs and skips`() = runTest {
        server.enqueue(MockResponse().setBody("""{"tracks":[{"language":"en","label":"English","src":"/subs/cno/movie/550/en-plain.vtt"}]}"""))
        val raw = OkHttpClient().newCall(okhttp3.Request.Builder().url(server.url("/api/subs")).build()).execute().body!!.string()
        val subs = json.decodeFromString(com.zenflix.core.model.SubsResponse.serializer(), raw)
        assertEquals(1, subs.tracks.size)
        assertEquals("en", subs.tracks[0].language)
    }
}
