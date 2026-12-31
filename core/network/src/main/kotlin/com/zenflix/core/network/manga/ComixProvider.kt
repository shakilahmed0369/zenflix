package com.zenflix.core.network.manga

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaPage
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import com.zenflix.core.model.isExplicitAdultMangaGenre
import com.zenflix.core.network.anime.HiddenWebViewCoordinator
import com.zenflix.core.network.di.MangaOkHttp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ComixProvider private constructor(
    private val client: OkHttpClient,
    private val json: Json,
    private val webViewCoordinator: HiddenWebViewCoordinator?,
    private val siteCheckOverride: (suspend () -> Boolean)?,
    private val requestIntervalMs: Long
) : MangaSourceProvider {

    @Inject
    constructor(
        @MangaOkHttp client: OkHttpClient,
        json: Json,
        webViewCoordinator: HiddenWebViewCoordinator
    ) : this(client, json, webViewCoordinator, null, DEFAULT_REQUEST_INTERVAL_MS)

    internal constructor(client: OkHttpClient, json: Json) : this(client, json, null, null, 0L)

    internal constructor(
        client: OkHttpClient,
        json: Json,
        siteCheck: suspend () -> Boolean
    ) : this(client, json, null, siteCheck, 0L)

    override val id: String = "comix"

    internal var baseUrl: String = "https://comix.li"

    private val keyMutex = Mutex()
    @Volatile
    private var activeKey: ComixSiteKey = ComixSiteKey.BUILTIN

    private val pacerMutex = Mutex()
    private var nextRequestAtNanos: Long = 0L

    private val siteCheckMutex = Mutex()
    @Volatile
    private var siteCheckPasses: Int = 0

    private val apiBase: String
        get() = "${baseUrl.trimEnd('/')}/api/v1"

    override suspend fun popular(page: Int, allowAdult: Boolean): List<MangaCard> =
        popular(page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun popular(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        fetchBrowse(page = page, allowAdult = allowAdult, orderKey = "order[score]")

    override suspend fun latest(page: Int, allowAdult: Boolean): List<MangaCard> =
        latest(page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun latest(page: Int, allowAdult: Boolean, preferredLanguage: String): List<MangaCard> =
        fetchBrowse(page = page, allowAdult = allowAdult, orderKey = "order[chapter_updated_at]")

    override suspend fun search(query: String, page: Int, allowAdult: Boolean): List<MangaCard> =
        search(query, page, allowAdult, MangaLanguageCatalog.DEFAULT)

    override suspend fun search(
        query: String,
        page: Int,
        allowAdult: Boolean,
        preferredLanguage: String
    ): List<MangaCard> = onIo {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@onIo emptyList()
        val url = "$apiBase/manga".toHttpUrl().newBuilder()
            .addQueryParameter("keyword", trimmed)
            .addQueryParameter("order[relevance]", "desc")
            .addQueryParameter("page", (page + 1).toString())
            .addQueryParameter("limit", BROWSE_PAGE_LIMIT.toString())
            .applyRatings(allowAdult)
            .build()
        val result = apiGetResult(url, refererPath = "/browse")
        parseMangaItems(result)
    }

    override suspend fun discover(
        filter: MangaSearchFilter,
        query: String,
        page: Int,
        allowAdult: Boolean,
        preferredLanguage: String
    ): List<MangaCard> = onIo {
        val trimmed = query.trim()
        val orderKey = when {
            trimmed.isNotEmpty() && filter.sort == MangaSort.POPULAR -> "order[relevance]"
            filter.sort == MangaSort.LATEST -> "order[chapter_updated_at]"
            filter.sort == MangaSort.NEWEST -> "order[created_at]"
            else -> "order[score]"
        }
        val explicitOnly = allowAdult && filter.genres.any { isExplicitAdultMangaGenre(it) }
        val builder = "$apiBase/manga".toHttpUrl().newBuilder()
            .addQueryParameter(orderKey, "desc")
            .addQueryParameter("page", (page + 1).toString())
            .addQueryParameter("limit", BROWSE_PAGE_LIMIT.toString())
            .applyRatings(allowAdult, explicitOnly)
        if (trimmed.isNotEmpty()) {
            builder.addQueryParameter("keyword", trimmed)
        }
        when (filter.format) {
            MangaFormatFilter.ALL -> Unit
            MangaFormatFilter.MANGA -> builder.addQueryParameter("types[]", "manga")
            MangaFormatFilter.MANHWA -> builder.addQueryParameter("types[]", "manhwa")
            MangaFormatFilter.MANHUA -> builder.addQueryParameter("types[]", "manhua")
        }
        if (filter.status != MangaStatusFilter.ANY && filter.status.comixValue.isNotBlank()) {
            builder.addQueryParameter("statuses[]", filter.status.comixValue)
        }
        val result = apiGetResult(builder.build(), refererPath = "/browse")
        parseMangaItems(result)
    }

    private suspend fun fetchBrowse(
        page: Int,
        allowAdult: Boolean,
        orderKey: String
    ): List<MangaCard> = onIo {
        val url = "$apiBase/manga".toHttpUrl().newBuilder()
            .addQueryParameter(orderKey, "desc")
            .addQueryParameter("page", (page + 1).toString())
            .addQueryParameter("limit", BROWSE_PAGE_LIMIT.toString())
            .applyRatings(allowAdult)
            .build()
        val result = apiGetResult(url, refererPath = "/browse")
        parseMangaItems(result)
    }

    override suspend fun getDetail(card: MangaCard, allowAdult: Boolean): MangaDetail =
        getDetail(card, allowAdult, MangaLanguageCatalog.DEFAULT, fallbackIfEmpty = true)

    override suspend fun getDetail(
        card: MangaCard,
        allowAdult: Boolean,
        preferredLanguage: String
    ): MangaDetail = getDetail(card, allowAdult, preferredLanguage, fallbackIfEmpty = true)

    override suspend fun getDetail(
        card: MangaCard,
        allowAdult: Boolean,
        preferredLanguage: String,
        fallbackIfEmpty: Boolean
    ): MangaDetail = onIo {
        val hid = extractHid(card.sourceId)
        val refererPath = "/title/$hid"
        val detailUrl = "$apiBase/manga/$hid".toHttpUrl()
        val detailObj = apiGetResult(detailUrl, refererPath = refererPath)
        val parsedCard = parseMangaCard(detailObj) ?: card

        val rawChapters = fetchAllChapters(hid, refererPath)
        val deduped = deduplicateChapters(rawChapters)
        val availableLanguages = deduped
            .map { it.chapter.language.lowercase() }
            .filter { it.isNotBlank() }
            .distinct()
            .ifEmpty { listOf("en") }

        val filtered = if (MangaLanguageCatalog.isAll(preferredLanguage)) {
            deduped
        } else {
            val matching = deduped.filter { entry ->
                MangaLanguageCatalog.matchesPreferred(entry.chapter.language, preferredLanguage)
            }
            if (matching.isEmpty() && fallbackIfEmpty) deduped else matching
        }

        val chapters = MangaParse.sortChapters(filtered.map { it.chapter })
        val description = detailObj.str("synopsis")?.takeIf { it.isNotBlank() }
            ?: MangaParse.html(detailObj.str("synopsisHtml"))
        val authors = termTitles(detailObj, "authors")
        val artists = termTitles(detailObj, "artists")
        val genres = buildList {
            addAll(termTitles(detailObj, "genres"))
            addAll(termTitles(detailObj, "demographics"))
            addAll(termTitles(detailObj, "formats"))
            addAll(termTitles(detailObj, "tags"))
            val rating = detailObj.str("contentRating")?.lowercase()
            if (rating == "erotica" || rating == "pornographic") {
                add(MangaProviderCatalog.ADULT_CONTENT_TAG)
            }
        }.distinct()

        MangaDetail(
            card = parsedCard,
            description = description,
            author = authors.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: parsedCard.author,
            artist = artists.takeIf { it.isNotEmpty() }?.joinToString(", "),
            genres = genres.ifEmpty { parsedCard.tags },
            status = parseStatus(detailObj.str("status")) ?: parsedCard.status,
            format = parsedCard.format,
            year = detailObj.int("year")?.takeIf { it > 0 } ?: parsedCard.year,
            rating = detailObj.dbl("ratedAvg")?.takeIf { it > 0.0 } ?: parsedCard.rating,
            chapters = chapters,
            availableLanguages = availableLanguages
        )
    }

    override suspend fun getPages(chapter: MangaChapter): MangaChapterPages = onIo {
        val chapterId = chapter.sourceId.trim().substringBefore('-')
        val url = "$apiBase/chapters/$chapterId".toHttpUrl().newBuilder()
            .addQueryParameter("v", "0")
            .addQueryParameter("w", "0")
            .build()
        val result = apiGetResult(url, refererPath = "/title")
        val pagesObj = result.obj("pages") ?: error("Comix returned no pages payload")
        val items = pagesObj.arr("items") ?: error("Comix returned no chapter images")
        val altDomains = pagesObj.arr("alt")?.mapNotNull { it.textValue() }.orEmpty()
        val alt2 = pagesObj.str("alt2")
        val altNode = pagesObj.str("alt_node")
        val pages = items.mapIndexedNotNull { index, el ->
            val obj = el.asObj() ?: return@mapIndexedNotNull null
            val imageUrl = obj.str("url") ?: return@mapIndexedNotNull null
            MangaPage(
                url = imageUrl,
                headers = emptyMap(),
                width = obj.int("width"),
                height = obj.int("height"),
                fallbackUrls = buildAltImageUrls(imageUrl, index, altDomains, alt2, altNode)
            )
        }
        if (pages.isEmpty()) error("Comix returned no pages for this chapter")
        MangaChapterPages(chapter = chapter, pages = pages)
    }

    private suspend fun fetchAllChapters(hid: String, refererPath: String): List<ChapterRecord> {
        val first = fetchChapterPage(hid, page = 1, refererPath = refererPath)
        val lastPage = first.lastPage.coerceAtLeast(1)
        if (lastPage == 1) return first.records
        val semaphore = Semaphore(MAX_CHAPTER_PAGE_CONCURRENCY)
        val rest = coroutineScope {
            (2..lastPage).map { p ->
                async {
                    semaphore.withPermit {
                        fetchChapterPage(hid, page = p, refererPath = refererPath).records
                    }
                }
            }.awaitAll()
        }
        return first.records + rest.flatten()
    }

    private suspend fun fetchChapterPage(
        hid: String,
        page: Int,
        refererPath: String
    ): ChapterPageResult {
        val url = "$apiBase/manga/$hid/chapters".toHttpUrl().newBuilder()
            .addQueryParameter("page", page.toString())
            .addQueryParameter("limit", CHAPTER_PAGE_LIMIT.toString())
            .addQueryParameter("order[number]", "desc")
            .addQueryParameter("v", "0")
            .addQueryParameter("w", "0")
            .build()
        val result = apiGetResult(url, refererPath = refererPath)
        val lastPage = result.obj("meta").int("lastPage") ?: 1
        val records = result.arr("items")?.mapNotNull { el ->
            parseChapter(el.asObj())
        }.orEmpty()
        return ChapterPageResult(lastPage = lastPage, records = records)
    }

    private suspend fun apiGetResult(
        url: HttpUrl,
        refererPath: String,
        retried: Boolean = false
    ): JsonObject {
        paceRequest()
        val key = activeKey
        val signedUrl = url.newBuilder()
            .addQueryParameter("_", key.sign(url))
            .build()
        val origin = baseUrl.trimEnd('/')
        val request = Request.Builder()
            .url(signedUrl)
            .header("User-Agent", MangaHttp.MOBILE_UA)
            .header("Accept", "application/json")
            .header("X-Requested-With", "XMLHttpRequest")
            .header("X-Rt", "0")
            .header("Referer", "$origin$refererPath")
            .header("Origin", origin)
            .build()
        val passesBefore = siteCheckPasses

        client.newCall(request).execute().use { response ->
            val rawBytes = response.body?.bytes() ?: ByteArray(0)
            val bodyText = if (response.header("x-enc") == ENCRYPTED_BODY_VERSION) {
                key.decrypt(rawBytes)
            } else {
                rawBytes.toString(Charsets.UTF_8)
            }
            val parsed = runCatching { json.parseToJsonElement(bodyText).asObj() }.getOrNull()

            if (response.isSuccessful) {
                return parsed?.obj("result") ?: error("Comix response missing result object")
            }

            val errorField = parsed?.str("error")?.lowercase()
            val codeField = parsed?.str("code")?.lowercase()
            if (!retried && (errorField == CAPTCHA_REQUIRED || codeField == CAPTCHA_REQUIRED)) {
                passSiteCheck(passesBefore)
                return apiGetResult(url, refererPath, retried = true)
            }
            if (!retried && (codeField in KEY_REFUSALS || errorField in KEY_REFUSALS)) {
                refreshSiteKey(failedKey = key)
                return apiGetResult(url, refererPath, retried = true)
            }
            if (!retried && response.code == 502) {
                delay(BAD_GATEWAY_RETRY_MS)
                return apiGetResult(url, refererPath, retried = true)
            }
            val errorMsg = when (errorField) {
                CAPTCHA_REQUIRED -> SITE_CHECK_FAILED_ERROR
                else -> parsed?.str("error") ?: "HTTP ${response.code}"
            }
            throw IOException("Comix request failed (${response.code}): $errorMsg")
        }
    }

    private suspend fun paceRequest() {
        if (requestIntervalMs <= 0L) return
        val waitMs = pacerMutex.withLock {
            val now = System.nanoTime()
            val slot = maxOf(now, nextRequestAtNanos)
            nextRequestAtNanos = slot + requestIntervalMs * 1_000_000L
            (slot - now) / 1_000_000L
        }
        if (waitMs > 0L) delay(waitMs)
    }

    private suspend fun passSiteCheck(passesBefore: Int) {
        val override = siteCheckOverride
        if (override != null) {
            siteCheckMutex.withLock {
                if (siteCheckPasses != passesBefore) return
                if (!override()) throw IOException(SITE_CHECK_FAILED_ERROR)
                siteCheckPasses += 1
            }
            return
        }
        siteCheckMutex.withLock {
            if (siteCheckPasses != passesBefore) return@withLock
            val coordinator = webViewCoordinator
                ?: throw IOException(SITE_CHECK_FAILED_ERROR)
            val origin = baseUrl.trimEnd('/')
            val challengeUrl = "$origin$WAF_CHALLENGE_PATH?return=/"
            val challengeHtml = fetchChallengeHtml(origin)
            val siteKey = TURNSTILE_SITE_KEY.find(challengeHtml)?.groupValues?.get(1)
                ?: throw IOException("Comix site check page did not provide a Turnstile key")
            val token = coordinator.getTurnstileToken(
                url = challengeUrl,
                siteKey = siteKey,
                userAgent = MangaHttp.MOBILE_UA
            ) ?: throw IOException(SITE_CHECK_FAILED_ERROR)
            val verifyUrl = "$origin$WAF_VERIFY_PATH"
            val verifyBody = buildJsonObject {
                put("cf_turnstile_token", JsonPrimitive(token))
            }.toString().toRequestBody(JSON_MEDIA_TYPE)
            paceRequest()
            val verifyRequest = Request.Builder()
                .url(verifyUrl)
                .header("User-Agent", MangaHttp.MOBILE_UA)
                .header("Accept", "application/json")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("X-Rt", "0")
                .header("Referer", challengeUrl)
                .header("Origin", origin)
                .post(verifyBody)
                .build()
            val verified = client.newCall(verifyRequest).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val obj = runCatching { json.parseToJsonElement(text).asObj() }.getOrNull()
                response.isSuccessful && obj?.bool("success") == true
            }
            if (!verified) throw IOException("Comix site check was rejected. Please try again.")
            siteCheckPasses += 1
        }
    }

    private suspend fun fetchChallengeHtml(origin: String): String {
        paceRequest()
        val request = Request.Builder()
            .url("$origin$WAF_CHALLENGE_PATH?return=/")
            .header("User-Agent", MangaHttp.MOBILE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Comix site check page failed (${response.code})")
            }
            return response.body?.string().orEmpty()
        }
    }

    private suspend fun fetchPublicText(
        url: String,
        referer: String,
        retried: Boolean = false
    ): String {
        paceRequest()
        val passesBefore = siteCheckPasses
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MangaHttp.MOBILE_UA)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .header("Referer", referer)
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val finalPath = response.request.url.encodedPath
            val challenged = finalPath == WAF_CHALLENGE_PATH ||
                (response.code == 403 && (body.contains("cf-turnstile", true) || body.contains("Security check", true)))
            if (challenged) {
                if (retried) throw IOException(SITE_CHECK_FAILED_ERROR)
                passSiteCheck(passesBefore)
                return fetchPublicText(url, referer, retried = true)
            }
            if (!response.isSuccessful) throw IOException("Comix request failed (${response.code})")
            return body
        }
    }

    private suspend fun refreshSiteKey(failedKey: ComixSiteKey) = keyMutex.withLock {
        if (activeKey.id != failedKey.id) return@withLock
        val coordinator = webViewCoordinator
            ?: throw IOException("Comix site key expired and no WebView extractor is available")
        val origin = baseUrl.trimEnd('/')

        val homeHtml = fetchPublicText("$origin/", referer = "$origin/")
        val mainUrl = MangaParse.doc(homeHtml, baseUrl)
            .selectFirst("script[src*='/dist/main-']")
            ?.absUrl("src")
            ?.takeIf { it.isNotBlank() }
            ?: throw IOException("Comix main bundle script not found")

        val mainSource = fetchPublicText(mainUrl, referer = "$origin/")
        val secureName = SECURE_IMPORT_REGEX.find(mainSource)?.groupValues?.get(1)
            ?: throw IOException("Comix secure key module reference not found")
        val secureUrl = mainUrl.toHttpUrl().resolve(secureName)?.toString()
            ?: throw IOException("Unable to resolve Comix secure module URL")

        val secureSource = fetchPublicText(secureUrl, referer = "$origin/")
        val captured = coordinator.extractComixKey("$origin/", secureSource)
            ?: throw IOException("Timed out extracting Comix site key")
        val refreshed = ComixSiteKey.parseCaptured(captured)
            ?: throw IOException("Invalid Comix site key payload extracted")
        activeKey = refreshed
    }

    private fun HttpUrl.Builder.applyRatings(
        allowAdult: Boolean,
        explicitOnly: Boolean = false
    ): HttpUrl.Builder {
        if (explicitOnly && allowAdult) {
            addQueryParameter("content_rating[]", "erotica")
            addQueryParameter("content_rating[]", "pornographic")
            return this
        }
        addQueryParameter("content_rating[]", "safe")
        addQueryParameter("content_rating[]", "suggestive")
        if (allowAdult) {
            addQueryParameter("content_rating[]", "erotica")
            addQueryParameter("content_rating[]", "pornographic")
        }
        return this
    }

    private fun parseMangaItems(result: JsonObject): List<MangaCard> =
        result.arr("items")
            ?.mapNotNull { parseMangaCard(it.asObj()) }
            .orEmpty()

    private fun parseMangaCard(obj: JsonObject?): MangaCard? {
        if (obj == null) return null
        val hid = obj.str("hid")
            ?: obj.str("url")?.let(::extractHid)?.takeIf { it.isNotEmpty() }
            ?: return null
        val title = obj.str("title") ?: return null
        val poster = obj.obj("poster")
        val rawCover = poster.str("large") ?: poster.str("medium")
        val coverUrl = MangaParse.absolute(baseUrl, rawCover)
        val originalLang = obj.str("originalLanguage")?.lowercase()
        val format = when (obj.str("type")?.lowercase()) {
            "manhwa" -> MangaFormat.MANHWA
            "manhua" -> MangaFormat.MANHUA
            "manga" -> MangaFormat.MANGA
            else -> MangaProviderCatalog.formatFromOriginalLanguage(originalLang)
        }
        val latestNumber = obj.str("latestChapter")?.takeIf { it != "0" }
            ?.let(MangaParse::cleanNumberLabel)
            ?.takeIf { it.isNotEmpty() }
        val rating = obj.str("contentRating")?.lowercase()
        val tags = buildList {
            addAll(termTitles(obj, "genres"))
            if (rating == "erotica" || rating == "pornographic") {
                add(MangaProviderCatalog.ADULT_CONTENT_TAG)
            }
        }.distinct()

        return MangaCard(
            providerId = id,
            sourceId = hid,
            title = title,
            coverUrl = coverUrl,
            coverHeaders = emptyMap(),
            author = termTitles(obj, "authors").firstOrNull(),
            status = parseStatus(obj.str("status")),
            format = format,
            year = obj.int("year")?.takeIf { it > 0 },
            rating = obj.dbl("ratedAvg")?.takeIf { it > 0.0 },
            latestChapter = latestNumber?.let { "Ch. $it" },
            tags = tags
        )
    }

    private fun parseChapter(obj: JsonObject?): ChapterRecord? {
        if (obj == null) return null
        val chapterId = obj.str("id")?.toLongOrNull() ?: return null
        val rawNumber = obj.str("number")
        val number = rawNumber?.toDoubleOrNull()
        val numberLabel = MangaParse.cleanNumberLabel(rawNumber)
        val volume = obj.int("volume") ?: 0
        val name = obj.str("name")
        val isOfficial = obj.bool("isOfficial") == true
        val votes = obj.int("votes") ?: 0
        val groupObj = obj.obj("group")
        val groupId = obj.int("groupId") ?: groupObj?.int("id")
        val groupName = groupObj?.str("name")
            ?: obj.obj("creator")?.str("name")
            ?: if (isOfficial) "Official" else null
        val language = obj.str("language")?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "en"

        val baseTitle = if (numberLabel.isBlank()) {
            name?.takeIf { it.isNotBlank() } ?: "Oneshot"
        } else {
            MangaParse.chapterTitle(numberLabel, name)
        }
        val title = if (volume > 0 && !baseTitle.startsWith("Vol.", ignoreCase = true)) {
            "Vol. $volume · $baseTitle"
        } else {
            baseTitle
        }

        val chapter = MangaChapter(
            providerId = id,
            sourceId = chapterId.toString(),
            title = title,
            number = number,
            numberLabel = numberLabel,
            publishedAt = parseRelativeDate(obj.str("createdAtFormatted")),
            scanlationGroup = groupName,
            language = language
        )
        return ChapterRecord(
            chapter = chapter,
            votes = votes,
            isOfficial = isOfficial,
            groupId = groupId,
            chapterId = chapterId
        )
    }

    private fun deduplicateChapters(records: List<ChapterRecord>): List<ChapterRecord> {
        val keyed = LinkedHashMap<Pair<Double, String>, ChapterRecord>()
        val unnumbered = ArrayList<ChapterRecord>()
        for (record in records) {
            val number = record.chapter.number
            if (number == null) {
                unnumbered += record
                continue
            }
            val key = number to record.chapter.language
            val existing = keyed[key]
            if (existing == null || isBetterChapter(candidate = record, current = existing)) {
                keyed[key] = record
            }
        }
        return (keyed.values + unnumbered).distinctBy { it.chapterId }
    }

    private fun isBetterChapter(candidate: ChapterRecord, current: ChapterRecord): Boolean {
        if (candidate.isOfficial != current.isOfficial) return candidate.isOfficial
        val candidateOfficialGroup = candidate.groupId == OFFICIAL_GROUP_ID
        val currentOfficialGroup = current.groupId == OFFICIAL_GROUP_ID
        if (candidateOfficialGroup != currentOfficialGroup) return candidateOfficialGroup
        if (candidate.votes != current.votes) return candidate.votes > current.votes
        return candidate.chapterId > current.chapterId
    }

    private fun buildAltImageUrls(
        primaryUrl: String,
        index: Int,
        altDomains: List<String>,
        alt2: String?,
        altNode: String?
    ): List<String> {
        val parsed = runCatching { primaryUrl.toHttpUrl() }.getOrNull() ?: return emptyList()
        val host = parsed.host
        val label = host.substringBefore('.')
        val domain = host.substringAfter('.', missingDelimiterValue = "")
        if (domain.isEmpty()) return emptyList()
        val domains = listOfNotNull(
            domain,
            altDomains.getOrNull(index % altDomains.size.coerceAtLeast(1)),
            alt2
        ).distinct()
        val labels = listOfNotNull(label, altNode).distinct()
        val candidateHosts = labels.flatMap { l -> domains.map { d -> "$l.$d" } } - host
        return candidateHosts.mapIndexed { altIdx, altHost ->
            parsed.newBuilder()
                .host(altHost)
                .setQueryParameter("r", (altIdx + 1).toString())
                .build()
                .toString()
        }
    }

    private fun termTitles(obj: JsonObject?, field: String): List<String> =
        (obj?.get(field) as? JsonArray)
            ?.mapNotNull { it.asObj().str("title") }
            .orEmpty()

    private fun extractHid(raw: String): String =
        raw.trim()
            .removePrefix("https://comix.li")
            .substringAfter("/title/", missingDelimiterValue = raw.trim())
            .removePrefix("/")
            .substringBefore('/')
            .substringBefore('-')

    private fun parseStatus(raw: String?): String? = when (raw?.lowercase()) {
        "releasing" -> "ongoing"
        "on_hiatus" -> "hiatus"
        "finished" -> "completed"
        "discontinued" -> "cancelled"
        else -> raw?.takeIf { it.isNotBlank() }
    }

    private fun parseRelativeDate(raw: String?): Long? {
        val trimmed = raw?.trim()?.lowercase()?.removeSuffix(" ago")?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val match = RELATIVE_DATE_REGEX.find(trimmed) ?: return null
        val amount = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2]
        val cal = Calendar.getInstance()
        when (unit) {
            "s", "sec", "secs" -> cal.add(Calendar.SECOND, -amount)
            "m", "min", "mins" -> cal.add(Calendar.MINUTE, -amount)
            "h", "hr", "hrs" -> cal.add(Calendar.HOUR_OF_DAY, -amount)
            "d", "day", "days" -> cal.add(Calendar.DAY_OF_YEAR, -amount)
            "w", "week", "weeks" -> cal.add(Calendar.WEEK_OF_YEAR, -amount)
            "mo", "mos", "month", "months" -> cal.add(Calendar.MONTH, -amount)
            "y", "yr", "yrs", "year", "years" -> cal.add(Calendar.YEAR, -amount)
            else -> return null
        }
        return cal.timeInMillis
    }

    private data class ChapterRecord(
        val chapter: MangaChapter,
        val votes: Int,
        val isOfficial: Boolean,
        val groupId: Int?,
        val chapterId: Long
    )

    private data class ChapterPageResult(
        val lastPage: Int,
        val records: List<ChapterRecord>
    )

    private companion object {
        const val BROWSE_PAGE_LIMIT = 28
        const val CHAPTER_PAGE_LIMIT = 100
        const val MAX_CHAPTER_PAGE_CONCURRENCY = 2
        const val DEFAULT_REQUEST_INTERVAL_MS = 400L
        const val ENCRYPTED_BODY_VERSION = "3"
        const val OFFICIAL_GROUP_ID = 10702
        const val BAD_GATEWAY_RETRY_MS = 250L
        const val CAPTCHA_REQUIRED = "captcha_required"
        const val WAF_CHALLENGE_PATH = "/@waf/challenge"
        const val WAF_VERIFY_PATH = "/@waf/verify"
        const val SITE_CHECK_FAILED_ERROR =
            "Comix requires a human verification check that could not be completed. Please try again."
        val KEY_REFUSALS = setOf("key_retired", "invalid_token", "missing_token")
        val SECURE_IMPORT_REGEX = Regex("""\./(secure-[\w-]+\.js)""")
        val TURNSTILE_SITE_KEY = Regex("""sitekey:\s*["']([^"']+)["']""")
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        val RELATIVE_DATE_REGEX =
            Regex("""^(\d+)\s*(s|sec|secs|m|min|mins|h|hr|hrs|d|day|days|w|week|weeks|mo|mos|month|months|y|yr|yrs|year|years)$""")
    }
}
