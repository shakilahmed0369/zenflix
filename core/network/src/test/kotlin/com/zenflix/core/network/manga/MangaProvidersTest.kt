package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaFormat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class MangaProvidersTest {

    private lateinit var server: MockWebServer
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }
    private val client = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun baseUrl(): String = server.url("/").toString().trimEnd('/')

    private fun enqueueJson(body: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json; charset=utf-8")
                .setBody(body)
        )
    }

    private fun enqueueHtml(body: String) {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html; charset=utf-8")
                .setBody(body)
        )
    }

    // region MangaDex

    private val mangadexCardJson = """
        {
          "id": "m-1",
          "type": "manga",
          "attributes": {
            "title": {"en": "Solo Leveling"},
            "description": {"en": "A hunter rises."},
            "originalLanguage": "ko",
            "status": "ongoing",
            "year": 2018,
            "tags": [
              {"id": "t1", "type": "genre", "attributes": {"name": {"en": "Action"}}},
              {"id": "t2", "type": "theme", "attributes": {"name": {"en": "Isekai"}}}
            ]
          },
          "relationships": [
            {"id": "a1", "type": "author", "attributes": {"name": "Chugong"}},
            {"id": "c1", "type": "cover_art", "attributes": {"fileName": "cover.jpg"}}
          ]
        }
    """.trimIndent()

    @Test
    fun mangadexPopularParsesCardsAndGatesAdultRatings() = runTest {
        val provider = MangaDexProvider(client, json)
        provider.baseUrl = baseUrl()

        enqueueJson("""{"result":"ok","data":[$mangadexCardJson]}""")
        val safeCards = provider.popular(page = 0, allowAdult = false)

        assertEquals(1, safeCards.size)
        val card = safeCards.first()
        assertEquals("mangadex", card.providerId)
        assertEquals("m-1", card.sourceId)
        assertEquals("Solo Leveling", card.title)
        assertEquals(MangaFormat.MANHWA, card.format)
        assertEquals("Chugong", card.author)
        assertEquals("ongoing", card.status)
        assertEquals(2018, card.year)
        assertEquals(listOf("Action", "Isekai"), card.tags)
        assertEquals("https://uploads.mangadex.org/covers/m-1/cover.jpg.512.jpg", card.coverUrl)
        assertEquals("https://mangadex.org/", card.coverHeaders["Referer"])

        val safeRequest = server.takeRequest()
        assertTrue(safeRequest.path.orEmpty().startsWith("/manga?"))
        assertTrue(safeRequest.path.orEmpty().contains("contentRating%5B%5D=safe"))
        assertTrue(safeRequest.path.orEmpty().contains("contentRating%5B%5D=suggestive"))
        assertFalse(safeRequest.path.orEmpty().contains("erotica"))
        assertFalse(safeRequest.path.orEmpty().contains("pornographic"))
        assertTrue(safeRequest.path.orEmpty().contains("includes%5B%5D=cover_art"))

        enqueueJson("""{"result":"ok","data":[$mangadexCardJson]}""")
        provider.popular(page = 0, allowAdult = true)
        val adultRequest = server.takeRequest()
        assertTrue(adultRequest.path.orEmpty().contains("contentRating%5B%5D=erotica"))
        assertTrue(adultRequest.path.orEmpty().contains("contentRating%5B%5D=pornographic"))
    }

    @Test
    fun mangadexDetailParsesFeedAndSortsChapters() = runTest {
        val provider = MangaDexProvider(client, json)
        provider.baseUrl = baseUrl()

        val detailJson = """
            {
              "result": "ok",
              "data": {
                "id": "m-1",
                "type": "manga",
                "attributes": {
                  "title": {"en": "Solo Leveling"},
                  "description": {"en": "A hunter rises."},
                  "originalLanguage": "ko",
                  "status": "ongoing",
                  "year": 2018,
                  "tags": [{"id": "t1", "attributes": {"name": {"en": "Action"}}}]
                },
                "relationships": [
                  {"id": "a1", "type": "author", "attributes": {"name": "Chugong"}},
                  {"id": "ar1", "type": "artist", "attributes": {"name": "Dubu"}},
                  {"id": "c1", "type": "cover_art", "attributes": {"fileName": "cover.jpg"}}
                ]
              }
            }
        """.trimIndent()
        val feedJson = """
            {
              "result": "ok",
              "data": [
                {
                  "id": "ch-10",
                  "type": "chapter",
                  "attributes": {
                    "volume": "2", "chapter": "10", "title": "Awakening",
                    "translatedLanguage": "en", "externalUrl": null,
                    "publishAt": "2024-01-06T23:45:33+00:00", "pages": 18
                  },
                  "relationships": [
                    {"id": "g1", "type": "scanlation_group", "attributes": {"name": "Asura"}}
                  ]
                },
                {
                  "id": "ch-2",
                  "type": "chapter",
                  "attributes": {
                    "volume": "1", "chapter": "2", "title": null,
                    "translatedLanguage": "en", "externalUrl": null,
                    "publishAt": "2023-12-01T10:00:00+00:00", "pages": 14
                  },
                  "relationships": []
                },
                {
                  "id": "ch-ext",
                  "type": "chapter",
                  "attributes": {
                    "chapter": "3", "title": "External",
                    "translatedLanguage": "en",
                    "externalUrl": "https://example.com/ch-3"
                  },
                  "relationships": []
                }
              ]
            }
        """.trimIndent()
        enqueueJson(detailJson)
        enqueueJson(feedJson)

        val detail = provider.getDetail(
            MangaCard(providerId = "mangadex", sourceId = "m-1", title = "Solo Leveling"),
            allowAdult = false
        )

        assertEquals("Solo Leveling", detail.card.title)
        assertEquals("A hunter rises.", detail.description)
        assertEquals("Chugong", detail.author)
        assertEquals("Dubu", detail.artist)
        assertEquals(MangaFormat.MANHWA, detail.format)
        assertEquals(listOf("Action"), detail.genres)
        assertEquals(2, detail.chapters.size)
        assertEquals("ch-2", detail.chapters[0].sourceId)
        assertEquals("Chapter 2", detail.chapters[0].title)
        assertEquals("ch-10", detail.chapters[1].sourceId)
        assertEquals("Chapter 10 · Awakening", detail.chapters[1].title)
        assertEquals("Asura", detail.chapters[1].scanlationGroup)
        assertEquals(18, detail.chapters[1].pageCount)
        assertNotNull(detail.chapters[1].publishedAt)

        val detailRequest = server.takeRequest()
        assertEquals("/manga/m-1?includes%5B%5D=cover_art&includes%5B%5D=author&includes%5B%5D=artist", detailRequest.path)
        val feedRequest = server.takeRequest()
        assertTrue(feedRequest.path.orEmpty().startsWith("/manga/m-1/feed?"))
        assertTrue(feedRequest.path.orEmpty().contains("translatedLanguage%5B%5D=en"))
    }

    @Test
    fun mangadexMultiLanguageFiltersAndFallsBackWhenPreferredHasNoChapters() = runTest {
        val provider = MangaDexProvider(client, json)
        provider.baseUrl = baseUrl()

        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "m-es",
                  "type": "manga",
                  "attributes": {
                    "title": {"en": "Leveling", "es": "Subiendo de Nivel"},
                    "originalLanguage": "ko",
                    "status": "ongoing",
                    "year": 2020,
                    "tags": []
                  },
                  "relationships": []
                }
              ]
            }
            """.trimIndent()
        )
        val esCards = provider.popular(page = 0, allowAdult = false, preferredLanguage = "es")
        assertEquals(1, esCards.size)
        assertEquals("Subiendo de Nivel", esCards[0].title)
        val popReq = server.takeRequest().path.orEmpty()
        assertTrue(popReq.contains("availableTranslatedLanguage%5B%5D=es"))
        assertTrue(popReq.contains("availableTranslatedLanguage%5B%5D=es-la"))

        // Detail with preferredLanguage = "de" returns empty feed first, then automatically falls back to all languages
        enqueueJson(
            """
            {
              "data": {
                "id": "m-es",
                "type": "manga",
                "attributes": {
                  "title": {"en": "Leveling", "es": "Subiendo de Nivel"},
                  "description": {"en": "English desc", "es": "Desc ES"},
                  "originalLanguage": "ko",
                  "status": "ongoing",
                  "year": 2020,
                  "availableTranslatedLanguages": ["en", "fr"],
                  "tags": []
                },
                "relationships": []
              }
            }
            """.trimIndent()
        )
        enqueueJson("""{"data": []}""")
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "ch-fr",
                  "type": "chapter",
                  "attributes": {
                    "chapter": "1",
                    "title": "Debut",
                    "translatedLanguage": "fr",
                    "externalUrl": null,
                    "pages": 12
                  },
                  "relationships": []
                }
              ]
            }
            """.trimIndent()
        )

        val detail = provider.getDetail(
            MangaCard(providerId = "mangadex", sourceId = "m-es", title = "Leveling"),
            allowAdult = false,
            preferredLanguage = "de"
        )
        assertEquals(1, detail.chapters.size)
        assertEquals("fr", detail.chapters[0].language)
        assertEquals(listOf("en", "fr"), detail.availableLanguages)

        server.takeRequest() // detail
        val firstFeed = server.takeRequest().path.orEmpty()
        assertTrue(firstFeed.contains("translatedLanguage%5B%5D=de"))
        val fallbackFeed = server.takeRequest().path.orEmpty()
        assertFalse(fallbackFeed.contains("translatedLanguage%5B%5D="))

        // Explicit strict pick (fallbackIfEmpty = false) does not fall back when selected language is empty
        enqueueJson(
            """
            {
              "data": {
                "id": "m-es",
                "type": "manga",
                "attributes": {
                  "title": {"en": "Leveling"},
                  "originalLanguage": "ko",
                  "availableTranslatedLanguages": ["de", "fr"],
                  "tags": []
                },
                "relationships": []
              }
            }
            """.trimIndent()
        )
        enqueueJson("""{"data": []}""")
        val strictDetail = provider.getDetail(
            MangaCard(providerId = "mangadex", sourceId = "m-es", title = "Leveling"),
            allowAdult = false,
            preferredLanguage = "de",
            fallbackIfEmpty = false
        )
        assertTrue(strictDetail.chapters.isEmpty())
        assertEquals(listOf("de", "fr"), strictDetail.availableLanguages)
        server.takeRequest()
        assertTrue(server.takeRequest().path.orEmpty().contains("translatedLanguage%5B%5D=de"))
    }

    @Test
    fun mangadexPagesUsesAtHomeServerAndFallsBackToDataSaver() = runTest {
        val provider = MangaDexProvider(client, json)
        provider.baseUrl = baseUrl()

        enqueueJson(
            """
            {
              "baseUrl": "https://cdn.mangadex.test",
              "chapter": {
                "hash": "hash-123",
                "data": ["1.png", "2.png"],
                "dataSaver": ["small-1.png"]
              }
            }
            """.trimIndent()
        )
        val chapter = MangaChapter(providerId = "mangadex", sourceId = "ch-10", title = "Chapter 10")
        val pages = provider.getPages(chapter)
        assertEquals(listOf("https://cdn.mangadex.test/data/hash-123/1.png", "https://cdn.mangadex.test/data/hash-123/2.png"), pages.pages.map { it.url })
        assertEquals("https://mangadex.org/", pages.pages[0].headers["Referer"])
        assertEquals("/at-home/server/ch-10", server.takeRequest().path)

        enqueueJson(
            """
            {
              "baseUrl": "https://cdn.mangadex.test",
              "chapter": {
                "hash": "hash-456",
                "data": [],
                "dataSaver": ["small-1.png"]
              }
            }
            """.trimIndent()
        )
        val saverPages = provider.getPages(chapter)
        assertEquals(listOf("https://cdn.mangadex.test/data/hash-456/small-1.png"), saverPages.pages.map { it.url })
    }

    // endregion

    // region Asura Scans

    private val asuraSeriesJson = """
        {
          "id": 6094,
          "slug": "solo-swordmaster",
          "title": "Solo Swordmaster",
          "description": "<p>A <strong>swordmaster</strong> rises.</p>",
          "cover": "https://cdn.asurascans.test/cover.webp",
          "status": "ongoing",
          "type": "manhwa",
          "artist": "Studio JHS",
          "release_year": 2025,
          "rating": 9.1,
          "genres": [{"id": 1, "name": "Action"}, {"id": 2, "name": "Fantasy"}],
          "latest_chapters": [
            {"id": 1, "number": 33, "slug": "chapter-33", "is_premium": false}
          ]
        }
    """.trimIndent()

    @Test
    fun asuraListParsesCardsAndSearchQuery() = runTest {
        val provider = AsuraScansProvider(client, json)
        provider.baseUrl = baseUrl()
        enqueueJson("""{"data":[$asuraSeriesJson],"meta":{"total":1}}""")

        val cards = provider.search("solo sword", page = 0, allowAdult = false)
        assertEquals(1, cards.size)
        val card = cards.first()
        assertEquals("asurascans", card.providerId)
        assertEquals("solo-swordmaster", card.sourceId)
        assertEquals("Solo Swordmaster", card.title)
        assertEquals(MangaFormat.MANHWA, card.format)
        assertEquals("Ch. 33", card.latestChapter)
        assertEquals("Studio JHS", card.author)
        assertEquals(2025, card.year)
        assertEquals(listOf("Action", "Fantasy"), card.tags)
        assertEquals("https://cdn.asurascans.test/cover.webp", card.coverUrl)
        assertEquals(baseUrl() + "/", card.coverHeaders["Referer"])

        val request = server.takeRequest()
        assertTrue(request.path.orEmpty().startsWith("/api/series?limit=24&offset=0&search=solo+sword"))
        assertEquals(baseUrl() + "/", request.getHeader("Referer"))
    }

    @Test
    fun asuraDetailAndPagesParseApiPayloads() = runTest {
        val provider = AsuraScansProvider(client, json)
        provider.baseUrl = baseUrl()

        enqueueJson("""{"series":$asuraSeriesJson,"linked_novel":null,"recommended_series":[]}""")
        enqueueJson(
            """
            {
              "data": [
                {"id": 2, "number": 33, "slug": "chapter-33", "page_count": 20, "is_premium": false, "published_at": "2026-12-29T15:41:06.697Z"},
                {"id": 3, "number": 32.5, "slug": "chapter-32-5", "page_count": 10, "is_premium": true, "published_at": "2026-12-28T15:41:06.697Z"},
                {"id": 1, "number": 32, "slug": "chapter-32", "page_count": 18, "is_premium": false, "published_at": "2026-12-27T15:41:06.697Z"}
              ]
            }
            """.trimIndent()
        )

        val detail = provider.getDetail(
            MangaCard(providerId = "asurascans", sourceId = "solo-swordmaster", title = ""),
            allowAdult = false
        )

        assertEquals("Solo Swordmaster", detail.card.title)
        assertEquals("A swordmaster rises.", detail.description)
        assertEquals("Studio JHS", detail.artist)
        assertEquals(MangaFormat.MANHWA, detail.format)
        assertEquals(2025, detail.year)
        assertEquals("ongoing", detail.status)
        assertEquals(listOf("Action", "Fantasy"), detail.genres)
        assertEquals(listOf(32.0, 33.0), detail.chapters.map { it.number })
        assertEquals(listOf("solo-swordmaster~32", "solo-swordmaster~33"), detail.chapters.map { it.sourceId })
        assertEquals(20, detail.chapters[1].pageCount)
        assertTrue(detail.chapters[1].publishedAt!! > 0L)
        assertEquals("/api/series/solo-swordmaster", server.takeRequest().path)
        assertEquals("/api/series/solo-swordmaster/chapters", server.takeRequest().path)

        enqueueJson(
            """
            {
              "data": {
                "access_gate": "",
                "chapter": {
                  "id": 2,
                  "number": 33,
                  "pages": [
                    {"url": "https://cdn.asurascans.test/p1.webp", "width": 900, "height": 1400},
                    {"url": "https://cdn.asurascans.test/p2.webp", "width": 900, "height": 1200}
                  ]
                }
              }
            }
            """.trimIndent()
        )
        val pages = provider.getPages(detail.chapters[1])
        assertEquals(2, pages.pages.size)
        assertEquals("https://cdn.asurascans.test/p1.webp", pages.pages[0].url)
        assertEquals(900, pages.pages[0].width)
        assertEquals(1400, pages.pages[0].height)
        assertEquals(baseUrl() + "/", pages.pages[0].headers["Referer"])
        assertEquals("/api/series/solo-swordmaster/chapters/33", server.takeRequest().path)
    }

    @Test
    fun asuraPagesSurfacesAccessGateMessage() = runTest {
        val provider = AsuraScansProvider(client, json)
        provider.baseUrl = baseUrl()
        enqueueJson("""{"data":{"access_gate":"Login required for premium chapter","chapter":{"pages":[]}}}""")
        val chapter = MangaChapter(providerId = "asurascans", sourceId = "solo-swordmaster~33", title = "Chapter 33")
        try {
            provider.getPages(chapter)
            fail("Expected access gate error")
        } catch (error: IllegalStateException) {
            assertTrue(error.message.orEmpty().contains("Login required"))
        }
    }

    // endregion

    // region Weeb Central

    @Test
    fun weebCentralListAndSearchParseCards() = runTest {
        val provider = WeebCentralProvider(client, json)
        provider.baseUrl = baseUrl()
        val html = """
            <html><body>
            <article class="bg-base-300 flex gap-4 p-4">
              <section>
                <a href="https://weebcentral.com/series/01J76XY7E9FNDZ1DBBM6PBJPFK/One-Piece">
                  <article><picture><img src="https://temp.compsci88.com/cover/fallback/01J76XY7E9FNDZ1DBBM6PBJPFK.jpg" alt="One Piece cover"></picture></article>
                </a>
              </section>
              <section>
                <a href="https://weebcentral.com/series/01J76XY7E9FNDZ1DBBM6PBJPFK/One-Piece"><h2>One Piece</h2></a>
                <span>Chapter 1203</span>
              </section>
            </article>
            </body></html>
        """.trimIndent()
        enqueueHtml(html)
        val results = provider.search("one piece", page = 0, allowAdult = false)
        assertEquals(1, results.size)
        val card = results.first()
        assertEquals("weebcentral", card.providerId)
        assertEquals("01J76XY7E9FNDZ1DBBM6PBJPFK", card.sourceId)
        assertEquals("One Piece", card.title)
        assertEquals("https://temp.compsci88.com/cover/fallback/01J76XY7E9FNDZ1DBBM6PBJPFK.jpg", card.coverUrl)
        assertEquals("Chapter 1203", card.latestChapter)
        assertEquals(baseUrl() + "/", card.coverHeaders["Referer"])

        val searchRequest = server.takeRequest()
        assertTrue(searchRequest.path.orEmpty().startsWith("/search/data?"))
        assertTrue(searchRequest.path.orEmpty().contains("text=one+piece"))
        assertTrue(searchRequest.path.orEmpty().contains("adult=False"))

        enqueueHtml(html)
        provider.latest(page = 0, allowAdult = true)
        val adultRequest = server.takeRequest()
        assertFalse(adultRequest.path.orEmpty().contains("adult=False"))
    }

    @Test
    fun weebCentralDetailAndPagesParseHtml() = runTest {
        val provider = WeebCentralProvider(client, json)
        provider.baseUrl = baseUrl()
        val seriesHtml = """
            <html><head>
              <meta property="og:title" content="One Piece | Weeb Central">
              <meta property="og:image" content="https://temp.compsci88.com/cover/fallback/ULID.jpg">
            </head><body>
              <h1>One Piece</h1>
              <ul>
                <li><strong>Description</strong><p>Pirate adventure.</p></li>
                <li><strong>Author(s): </strong><span>ODA Eiichiro</span></li>
                <li><strong>Type: </strong><a>Manga</a></li>
                <li><strong>Status: </strong><a>Ongoing</a></li>
                <li><strong>Released: </strong><span>1997</span></li>
                <li><strong>Tags(s): </strong><span><a>Action</a>, <a>Adventure</a></span></li>
              </ul>
            </body></html>
        """.trimIndent()
        val chaptersHtml = """
            <html><body>
              <div>
                <a href="/chapters/CH2"><span>Chapter 2</span><span>Last Read</span><time datetime="2024-01-02T00:00:00Z">Jan 2</time></a>
                <a href="/chapters/CH1"><span>Chapter 1</span><time datetime="2024-01-01T00:00:00Z">Jan 1</time></a>
              </div>
            </body></html>
        """.trimIndent()
        enqueueHtml(seriesHtml)
        enqueueHtml(chaptersHtml)

        val detail = provider.getDetail(
            MangaCard(providerId = "weebcentral", sourceId = "ULID", title = ""),
            allowAdult = false
        )
        assertEquals("One Piece", detail.card.title)
        assertEquals("Pirate adventure.", detail.description)
        assertEquals("ODA Eiichiro", detail.author)
        assertEquals("Ongoing", detail.status)
        assertEquals("1997", detail.card.year?.toString())
        assertEquals(MangaFormat.MANGA, detail.format)
        assertEquals(listOf("Action", "Adventure"), detail.genres)
        assertEquals(listOf("CH1", "CH2"), detail.chapters.map { it.sourceId })
        assertEquals(listOf("Chapter 1", "Chapter 2"), detail.chapters.map { it.title })
        assertNotNull(detail.chapters[0].publishedAt)
        assertEquals("/series/ULID", server.takeRequest().path)
        assertEquals("/series/ULID/full-chapter-list", server.takeRequest().path)

        enqueueHtml(
            """
            <html><body>
            <section id="chapter-images">
              <img src="https://temp.compsci88.com/manga/One-Piece/1203-001.png">
              <img src="https://temp.compsci88.com/manga/One-Piece/1203-002.png">
              <img src="/static/images/broken_image.jpg">
            </section>
            </body></html>
            """.trimIndent()
        )
        val pages = provider.getPages(detail.chapters[1])
        assertEquals(2, pages.pages.size)
        assertEquals("https://temp.compsci88.com/manga/One-Piece/1203-001.png", pages.pages[0].url)
        assertEquals(baseUrl() + "/", pages.pages[0].headers["Referer"])
        assertEquals("/chapters/CH2/images?reading_style=long_strip", server.takeRequest().path)
    }

    // endregion

    // region MangaPill

    @Test
    fun mangapillParsesHomeAndSearchCards() = runTest {
        val provider = MangaPillProvider(client, json)
        provider.baseUrl = baseUrl()
        val html = """
            <html><body>
            <div class="rounded">
              <a href="/chapters/2-11203000/one-piece-chapter-1203">
                <img data-src="https://cdn.mangapill.test/2.webp" alt="One Piece Chapter 1203">
              </a>
              <div class="h-16 pt-2 text-sm">
                <a href="/chapters/2-11203000/one-piece-chapter-1203">
                  <div class="text-lg font-black leading-tight">#1203</div>
                </a>
                <a href="/manga/2/one-piece">
                  <div class="leading-tight font-bold text-sm text-secondary line-clamp-2">One Piece</div>
                </a>
              </div>
            </div>
            <div>
              <a href="/manga/2/one-piece" class="relative block">
                <figure><img data-src="https://cdn.mangapill.test/2.webp" alt="One Piece One Piece"></figure>
              </a>
              <div class="flex flex-col justify-end">
                <a href="/manga/2/one-piece" class="mb-2">
                  <div class="mt-3 font-black leading-tight line-clamp-2">One Piece</div>
                </a>
                <div class="flex flex-wrap gap-1 mt-1">
                  <div class="bg-purple-500">manga</div>
                  <div class="bg-green-500">1997</div>
                </div>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        enqueueHtml(html)
        val cards = provider.popular(page = 0, allowAdult = false)
        assertEquals(1, cards.size)
        val card = cards.first()
        assertEquals("mangapill", card.providerId)
        assertEquals("2/one-piece", card.sourceId)
        assertEquals("One Piece", card.title)
        assertEquals("https://cdn.mangapill.test/2.webp", card.coverUrl)
        assertEquals(MangaFormat.MANGA, card.format)
        assertEquals(1997, card.year)
        assertEquals(baseUrl() + "/", card.coverHeaders["Referer"])
        assertEquals("/", server.takeRequest().path)

        enqueueHtml(html)
        provider.search("one piece", page = 0, allowAdult = false)
        val searchRequest = server.takeRequest()
        assertTrue(searchRequest.path.orEmpty().startsWith("/search?q=one+piece"))

        enqueueHtml(html)
        provider.latest(page = 0, allowAdult = false)
        assertEquals("/mangas/new?page=1", server.takeRequest().path)
    }

    @Test
    fun mangapillDetailAndPagesParseHtml() = runTest {
        val provider = MangaPillProvider(client, json)
        provider.baseUrl = baseUrl()
        val detailHtml = """
            <html><head>
              <meta property="og:image" content="https://cdn.mangapill.test/cover.jpg">
            </head><body>
              <h1 class="font-bold text-lg">One Piece</h1>
              <p class="text-sm text--secondary">Pirate king story.</p>
              <div><label class="text-secondary">Type</label><div>manga</div></div>
              <div><label class="text-secondary">Status</label><div>publishing</div></div>
              <div><label class="text-secondary">Year</label><div>1997</div></div>
              <div>
                <label class="text-secondary">Genres</label>
                <a href="/search?genre=Action">Action</a>
                <a href="/search?genre=Adventure">Adventure</a>
              </div>
              <a href="/chapters/2-11203000/one-piece-chapter-1203">Chapter 1203</a>
              <a href="/chapters/2-11202000/one-piece-chapter-1202">Chapter 1202</a>
            </body></html>
        """.trimIndent()
        enqueueHtml(detailHtml)
        val detail = provider.getDetail(
            MangaCard(providerId = "mangapill", sourceId = "2/one-piece", title = ""),
            allowAdult = false
        )
        assertEquals("One Piece", detail.card.title)
        assertEquals("Pirate king story.", detail.description)
        assertEquals("publishing", detail.status)
        assertEquals(1997, detail.year)
        assertEquals(MangaFormat.MANGA, detail.format)
        assertEquals(listOf("Action", "Adventure"), detail.genres)
        assertEquals(listOf(1202.0, 1203.0), detail.chapters.map { it.number })
        assertEquals(
            listOf("2-11202000/one-piece-chapter-1202", "2-11203000/one-piece-chapter-1203"),
            detail.chapters.map { it.sourceId }
        )
        assertEquals("/manga/2/one-piece", server.takeRequest().path)

        enqueueHtml(
            """
            <html><body>
              <img class="js-page" data-src="https://cdn.mangapill.test/p1.png" width="1644" height="2400"/>
              <img class="js-page" data-src="https://cdn.mangapill.test/p2.png"/>
            </body></html>
            """.trimIndent()
        )
        val pages = provider.getPages(detail.chapters[1])
        assertEquals(2, pages.pages.size)
        assertEquals("https://cdn.mangapill.test/p1.png", pages.pages[0].url)
        assertEquals(1644, pages.pages[0].width)
        assertEquals(2400, pages.pages[0].height)
        assertEquals(baseUrl() + "/", pages.pages[0].headers["Referer"])
        assertEquals("/chapters/2-11203000/one-piece-chapter-1203", server.takeRequest().path)
    }

    // endregion

    // region MangaRead

    @Test
    fun mangareadParsesListAndSearchCards() = runTest {
        val provider = MangaReadProvider(client, json)
        provider.baseUrl = baseUrl()
        val listHtml = """
            <html><body>
            <div class="page-item-detail manga">
              <div class="item-thumb c-image-hover">
                <a href="https://www.mangaread.org/manga/solo-leveling-ragnarok/" title="SOLO LEVELING RAGNAROK">
                  <img src="https://www.mangaread.org/uploads/cover.gif" alt="cover">
                </a>
              </div>
              <div class="item-summary">
                <div class="post-title font-title">
                  <h3 class="h5"><a href="https://www.mangaread.org/manga/solo-leveling-ragnarok/">SOLO LEVELING RAGNAROK</a></h3>
                </div>
                <div><span>Manhwa</span></div>
                <div class="list-chapter">
                  <div class="chapter-item">
                    <span class="chapter"><a href="https://www.mangaread.org/manga/solo-leveling-ragnarok/chapter-78/">Chapter 78</a></span>
                    <span class="chapter-release-date">Dec 29, 2026</span>
                  </div>
                </div>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        enqueueHtml(listHtml)
        val cards = provider.popular(page = 0, allowAdult = false)
        assertEquals(1, cards.size)
        val card = cards.first()
        assertEquals("mangaread", card.providerId)
        assertEquals("solo-leveling-ragnarok", card.sourceId)
        assertEquals("SOLO LEVELING RAGNAROK", card.title)
        assertEquals("https://www.mangaread.org/uploads/cover.gif", card.coverUrl)
        assertEquals("Chapter 78", card.latestChapter)
        assertEquals(MangaFormat.MANHWA, card.format)
        assertEquals("/manga/?m_orderby=views", server.takeRequest().path)

        enqueueHtml(
            """
            <html><body>
            <div class="c-tabs-item__content">
              <div class="tab-thumb c-image-hover">
                <a href="https://www.mangaread.org/manga/magic-emperor/">
                  <img src="https://www.mangaread.org/uploads/me.png" alt="Magic Emperor">
                </a>
              </div>
              <div class="tab-summary">
                <div class="post-title"><h3 class="h5"><a href="https://www.mangaread.org/manga/magic-emperor/">Magic Emperor</a></h3></div>
                <div class="latest-chap"><span class="chapter"><a href="https://www.mangaread.org/manga/magic-emperor/chapter-700/">Chapter 700</a></span></div>
              </div>
            </div>
            </body></html>
            """.trimIndent()
        )
        val searchCards = provider.search("magic", page = 0, allowAdult = false)
        assertEquals(1, searchCards.size)
        assertEquals("magic-emperor", searchCards.first().sourceId)
        assertEquals("Magic Emperor", searchCards.first().title)
        assertEquals("Chapter 700", searchCards.first().latestChapter)
        val searchRequest = server.takeRequest()
        assertTrue(searchRequest.path.orEmpty().startsWith("/?s=magic&post_type=wp-manga"))
    }

    @Test
    fun mangareadDetailAndPagesParseHtml() = runTest {
        val provider = MangaReadProvider(client, json)
        provider.baseUrl = baseUrl()
        val detailHtml = """
            <html><body>
              <div class="post-title"><h1> Solo Leveling: Ragnarok </h1></div>
              <div class="summary_image">
                <img src="https://www.mangaread.org/uploads/slr.gif" alt="cover">
              </div>
              <div class="description-summary">
                <div class="summary__content"><p>Shadow monarch returns.</p></div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Author(s)</h5></div>
                <div class="summary-content"><div class="author-content"><a>Daul</a></div></div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Artist(s)</h5></div>
                <div class="summary-content"><div class="artist-content"><a>Gee So-Lyung</a></div></div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Genre(s)</h5></div>
                <div class="summary-content">
                  <div class="genres-content">
                    <a href="https://www.mangaread.org/genres/manhwa/">Manhwa</a>
                    <a href="https://www.mangaread.org/genres/fantasy/">Fantasy</a>
                  </div>
                </div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Type</h5></div>
                <div class="summary-content">Manhwa</div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Release</h5></div>
                <div class="summary-content">2024</div>
              </div>
              <div class="post-content_item">
                <div class="summary-heading"><h5>Status</h5></div>
                <div class="summary-content">OnGoing</div>
              </div>
              <div class="wp-manga-chapter">
                <a href="https://www.mangaread.org/manga/solo-leveling-ragnarok/chapter-78/"> Chapter 78 </a>
                <span class="chapter-release-date">Dec 29, 2026</span>
              </div>
              <div class="wp-manga-chapter">
                <a href="https://www.mangaread.org/manga/solo-leveling-ragnarok/chapter-77/"> Chapter 77 </a>
                <span class="chapter-release-date">Nov 20, 2026</span>
              </div>
            </body></html>
        """.trimIndent()
        enqueueHtml(detailHtml)
        val detail = provider.getDetail(
            MangaCard(providerId = "mangaread", sourceId = "solo-leveling-ragnarok", title = ""),
            allowAdult = false
        )
        assertEquals("Solo Leveling: Ragnarok", detail.card.title)
        assertEquals("Shadow monarch returns.", detail.description)
        assertEquals("https://www.mangaread.org/uploads/slr.gif", detail.card.coverUrl)
        assertEquals("Daul", detail.author)
        assertEquals("Gee So-Lyung", detail.artist)
        assertEquals(listOf("Manhwa", "Fantasy"), detail.genres)
        assertEquals(MangaFormat.MANHWA, detail.format)
        assertEquals(2024, detail.year)
        assertEquals("OnGoing", detail.status)
        assertEquals(listOf(77.0, 78.0), detail.chapters.map { it.number })
        assertEquals(
            listOf("solo-leveling-ragnarok/chapter-77", "solo-leveling-ragnarok/chapter-78"),
            detail.chapters.map { it.sourceId }
        )
        assertEquals("/manga/solo-leveling-ragnarok/", server.takeRequest().path)

        enqueueHtml(
            """
            <html><body>
            <div class="reading-content">
              <img id="image-0" src="
                  https://www.mangaread.org/uploads/1.jpg" class="wp-manga-chapter-img">
              <img id="image-1" src="https://www.mangaread.org/uploads/2.jpg" class="wp-manga-chapter-img">
            </div>
            </body></html>
            """.trimIndent()
        )
        val pages = provider.getPages(detail.chapters[1])
        assertEquals(2, pages.pages.size)
        assertEquals("https://www.mangaread.org/uploads/1.jpg", pages.pages[0].url)
        assertEquals("https://www.mangaread.org/uploads/2.jpg", pages.pages[1].url)
        assertEquals(baseUrl() + "/", pages.pages[0].headers["Referer"])
        assertEquals("/manga/solo-leveling-ragnarok/chapter-78/", server.takeRequest().path)
    }

    // endregion

    // region Comix

    private fun encryptComixV3(
        jsonBody: String,
        mask: ByteArray,
        start: Int = 1029
    ): ByteArray {
        val raw = jsonBody.toByteArray(Charsets.UTF_8)
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        val deflated = ByteArrayOutputStream().use { out ->
            deflater.setInput(raw)
            deflater.finish()
            val buf = ByteArray(1024)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
            }
            deflater.end()
            out.toByteArray()
        }
        val rot = start % 1024
        return ByteArray(deflated.size + 2).apply {
            this[0] = ((start ushr 8) and 0xFF).toByte()
            this[1] = (start and 0xFF).toByte()
            for (i in deflated.indices) {
                this[2 + i] = (deflated[i].toInt() xor mask[(rot + i) % 1024].toInt()).toByte()
            }
        }
    }

    private fun enqueueComixEncrypted(jsonBody: String, mask: ByteArray, start: Int = 1029) {
        val payload = encryptComixV3(jsonBody, mask, start)
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/octet-stream")
                .setHeader("x-enc", "3")
                .setBody(Buffer().write(payload))
        )
    }

    @Test
    fun comixSiteKeySignsCanonicalUrlsAndDecryptsV3Payloads() {
        val key = ComixSiteKey.BUILTIN
        assertEquals("byd", key.id)
        assertEquals(
            "byd~cR7I3m5g4Dq66z_B",
            key.sign(
                "https://comix.li/api/v1/manga?order[score]=desc&page=1&limit=28&content_rating[]=safe&content_rating[]=suggestive".toHttpUrl()
            )
        )
        assertEquals(
            "byd~nXBugLKKeefBjWR8",
            key.sign(
                "https://comix.li/api/v1/manga?keyword=solo%20leveling&page=1&limit=28&content_rating[]=safe&content_rating[]=suggestive".toHttpUrl()
            )
        )
        assertEquals(
            "byd~Lc7ZYooDJzrWKswM",
            key.sign("https://comix.li/api/v1/manga/0j5d".toHttpUrl())
        )
        assertEquals(
            "byd~Rt0CV2urEAhWvimO",
            key.sign("https://comix.li/api/v1/manga/0j5d/recommended".toHttpUrl())
        )

        val mask = ByteArray(1024) { ((it * 37 + 13) and 0xFF).toByte() }
        val material = ByteArray(ComixSiteKey.MATERIAL_SIZE)
        mask.copyInto(material, destinationOffset = 64)
        val parsed = ComixSiteKey.parseCaptured(
            buildString {
                append("tst")
                material.forEach { b -> append(',').append(b.toInt() and 0xFF) }
            }
        )
        assertNotNull(parsed)
        val expected = """{"status":"ok","result":{"value":42}}"""
        assertEquals(expected, parsed!!.decrypt(encryptComixV3(expected, mask, start = 1537)))
    }

    @Test
    fun comixPopularLatestSearchSignRequestsAndFilterAdultContent() = runTest {
        val provider = ComixProvider(client, json)
        provider.baseUrl = baseUrl()

        val listJson = """
            {
              "status": "ok",
              "result": {
                "items": [
                  {
                    "hid": "0j5d",
                    "title": "Star-Embracing Swordmaster",
                    "type": "manhwa",
                    "status": "releasing",
                    "originalLanguage": "ko",
                    "poster": { "large": "/images/covers/star.jpg" },
                    "latestChapter": 151.5,
                    "year": 2023,
                    "ratedAvg": 9.6,
                    "contentRating": "safe",
                    "genres": [{ "id": 6, "title": "Action" }]
                  }
                ]
              }
            }
        """.trimIndent()

        enqueueJson(listJson)
        val popular = provider.popular(page = 0, allowAdult = false)
        assertEquals(1, popular.size)
        assertEquals("0j5d", popular.first().sourceId)
        assertEquals("Star-Embracing Swordmaster", popular.first().title)
        assertEquals("${baseUrl()}/images/covers/star.jpg", popular.first().coverUrl)
        assertEquals(MangaFormat.MANHWA, popular.first().format)
        assertEquals("Ch. 151.5", popular.first().latestChapter)
        assertEquals("ongoing", popular.first().status)
        assertTrue(popular.first().coverHeaders.isEmpty())

        val popReq = server.takeRequest()
        val popUrl = popReq.requestUrl!!
        assertEquals("/api/v1/manga", popUrl.encodedPath)
        assertEquals("1", popUrl.queryParameter("page"))
        assertEquals("desc", popUrl.queryParameter("order[score]"))
        assertEquals(listOf("safe", "suggestive"), popUrl.queryParameterValues("content_rating[]"))
        assertTrue(popUrl.queryParameter("_")?.startsWith("byd~") == true)
        assertEquals("XMLHttpRequest", popReq.getHeader("X-Requested-With"))

        enqueueJson(listJson)
        provider.latest(page = 1, allowAdult = true)
        val latestUrl = server.takeRequest().requestUrl!!
        assertEquals("2", latestUrl.queryParameter("page"))
        assertEquals("desc", latestUrl.queryParameter("order[chapter_updated_at]"))
        assertEquals(
            listOf("safe", "suggestive", "erotica", "pornographic"),
            latestUrl.queryParameterValues("content_rating[]")
        )

        enqueueJson(listJson)
        val searched = provider.search("solo leveling", page = 0, allowAdult = false)
        assertEquals(1, searched.size)
        val searchUrl = server.takeRequest().requestUrl!!
        assertEquals("solo leveling", searchUrl.queryParameter("keyword"))
        assertEquals("desc", searchUrl.queryParameter("order[relevance]"))
    }

    @Test
    fun comixDetailDeduplicatesChaptersSupportsLanguagesAndDecryptsPages() = runTest {
        val provider = ComixProvider(client, json)
        provider.baseUrl = baseUrl()

        val mask = ByteArray(1024) { ((it * 29 + 7) and 0xFF).toByte() }
        val material = ByteArray(ComixSiteKey.MATERIAL_SIZE)
        mask.copyInto(material, destinationOffset = 64)
        val capturedPayload = buildString {
            append("tst")
            material.forEach { b -> append(',').append(b.toInt() and 0xFF) }
        }
        val testKey = ComixSiteKey.parseCaptured(capturedPayload)!!
        val field = ComixProvider::class.java.getDeclaredField("activeKey")
        field.isAccessible = true
        field.set(provider, testKey)

        val detailJson = """
            {
              "status": "ok",
              "result": {
                "hid": "0j5d",
                "title": "Star-Embracing Swordmaster",
                "type": "manhwa",
                "status": "releasing",
                "originalLanguage": "ko",
                "poster": { "large": "/images/covers/star.jpg" },
                "year": 2023,
                "ratedAvg": 9.6,
                "synopsis": "Streetwise orphan Vlad picks up a sentient sword.",
                "authors": [{ "title": "Hong Dae Eui" }],
                "artists": [{ "title": "Juno" }],
                "genres": [{ "title": "Action" }, { "title": "Fantasy" }]
              }
            }
        """.trimIndent()
        val chaptersPage1 = """
            {
              "status": "ok",
              "result": {
                "items": [
                  {
                    "id": 1001,
                    "number": 10,
                    "volume": 0,
                    "name": "Unofficial Fan",
                    "language": "en",
                    "isOfficial": false,
                    "votes": 99,
                    "groupId": 200,
                    "group": { "name": "FanGroup" },
                    "createdAtFormatted": "15h ago"
                  },
                  {
                    "id": 1002,
                    "number": 10,
                    "volume": 1,
                    "name": "Official Release",
                    "language": "en",
                    "isOfficial": true,
                    "votes": 5,
                    "groupId": 1,
                    "group": { "name": "WebToon" },
                    "createdAtFormatted": "12h ago"
                  },
                  {
                    "id": 1003,
                    "number": 10,
                    "language": "es",
                    "isOfficial": false,
                    "votes": 12,
                    "group": { "name": "FansES" },
                    "createdAtFormatted": "1d ago"
                  }
                ],
                "meta": { "page": 1, "lastPage": 2 }
              }
            }
        """.trimIndent()
        val chaptersPage2 = """
            {
              "status": "ok",
              "result": {
                "items": [
                  {
                    "id": 1004,
                    "number": 1,
                    "language": "en",
                    "isOfficial": false,
                    "votes": 20,
                    "groupId": 10702,
                    "group": { "name": "OfficialGroup" },
                    "createdAtFormatted": "3mos ago"
                  }
                ],
                "meta": { "page": 2, "lastPage": 2 }
              }
            }
        """.trimIndent()

        enqueueComixEncrypted(detailJson, mask)
        enqueueComixEncrypted(chaptersPage1, mask)
        enqueueComixEncrypted(chaptersPage2, mask)

        val enDetail = provider.getDetail(
            MangaCard(providerId = "comix", sourceId = "0j5d", title = ""),
            allowAdult = false,
            preferredLanguage = "en",
            fallbackIfEmpty = true
        )
        assertEquals("Hong Dae Eui", enDetail.author)
        assertEquals("Juno", enDetail.artist)
        assertEquals(listOf("en", "es"), enDetail.availableLanguages)
        assertEquals(listOf("1004", "1002"), enDetail.chapters.map { it.sourceId })
        assertEquals("Vol. 1 · Chapter 10 · Official Release", enDetail.chapters[1].title)
        assertEquals("WebToon", enDetail.chapters[1].scanlationGroup)
        assertNotNull(enDetail.chapters[0].publishedAt)
        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        enqueueComixEncrypted(detailJson, mask)
        enqueueComixEncrypted(chaptersPage1, mask)
        enqueueComixEncrypted(chaptersPage2, mask)
        val esDetail = provider.getDetail(
            MangaCard(providerId = "comix", sourceId = "0j5d", title = ""),
            allowAdult = false,
            preferredLanguage = "es",
            fallbackIfEmpty = false
        )
        assertEquals(listOf("1003"), esDetail.chapters.map { it.sourceId })
        server.takeRequest()
        server.takeRequest()
        server.takeRequest()

        val pagesJson = """
            {
              "status": "ok",
              "result": {
                "pages": {
                  "alt": ["coolmind88.site"],
                  "alt2": "kkplayer.wtf",
                  "alt_node": "1xx",
                  "items": [
                    { "width": 1200, "height": 2400, "url": "https://rxn.cdn.example/hi/1.jpg" },
                    { "width": 1200, "height": 2400, "url": "https://rxn.cdn.example/hi/2.jpg" }
                  ]
                }
              }
            }
        """.trimIndent()
        enqueueComixEncrypted(pagesJson, mask)
        val pages = provider.getPages(enDetail.chapters[1])
        assertEquals(2, pages.pages.size)
        assertEquals("https://rxn.cdn.example/hi/1.jpg", pages.pages[0].url)
        assertEquals(1200, pages.pages[0].width)
        assertEquals(2400, pages.pages[0].height)
        assertTrue(pages.pages[0].fallbackUrls.contains("https://rxn.coolmind88.site/hi/1.jpg?r=1"))
        assertTrue(pages.pages[0].fallbackUrls.contains("https://1xx.kkplayer.wtf/hi/1.jpg?r=5"))
        val pagesReq = server.takeRequest()
        assertEquals("/api/v1/chapters/1002", pagesReq.requestUrl?.encodedPath)
    }

    @Test
    fun comixCaptchaChallengeRunsSiteCheckAndRetriesOnce() = runTest {
        var siteChecks = 0
        val provider = ComixProvider(client, json) {
            siteChecks += 1
            true
        }
        provider.baseUrl = baseUrl()

        val listJson = """
            {
              "status": "ok",
              "result": {
                "items": [
                  { "hid": "0j5d", "title": "Star-Embracing Swordmaster" }
                ]
              }
            }
        """.trimIndent()
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"captcha_required","challenge":"/@waf/challenge"}""")
        )
        enqueueJson(listJson)

        val popular = provider.popular(page = 0, allowAdult = false)
        assertEquals(1, popular.size)
        assertEquals("0j5d", popular.first().sourceId)
        assertEquals(1, siteChecks)

        val first = server.takeRequest()
        val second = server.takeRequest()
        assertEquals("/api/v1/manga", first.requestUrl?.encodedPath)
        assertEquals("/api/v1/manga", second.requestUrl?.encodedPath)
        assertTrue(second.requestUrl?.queryParameter("_")?.startsWith("byd~") == true)
        assertEquals(first.requestUrl?.queryParameter("_"), second.requestUrl?.queryParameter("_"))
    }

    @Test
    fun comixCaptchaChallengeFailureThrowsClearError() = runTest {
        val provider = ComixProvider(client, json) { false }
        provider.baseUrl = baseUrl()
        server.enqueue(
            MockResponse()
                .setResponseCode(403)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"error":"captcha_required","challenge":"/@waf/challenge"}""")
        )

        val error = runCatching { provider.popular(page = 0, allowAdult = false) }.exceptionOrNull()
        assertNotNull(error)
        assertTrue(error is java.io.IOException)
        assertTrue(error?.message.orEmpty().contains("human verification"))
        assertEquals(1, server.requestCount)
    }

    // endregion
}
