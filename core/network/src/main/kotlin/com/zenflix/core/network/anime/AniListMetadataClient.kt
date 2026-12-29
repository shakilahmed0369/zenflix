package com.zenflix.core.network.anime

import com.zenflix.core.model.AnimeMetadataInfo
import com.zenflix.core.network.di.AnimeOkHttp
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class KonohaBangumiInfo(
    val id: Int? = null,
    val name: String? = null,
    val name_cn: String? = null,
    val search_names: List<String> = emptyList()
)

@Serializable
data class KonohaXfdmCache(
    val base: String = "",
    val episodes: Map<String, String> = emptyMap()
) {
    fun urlFor(episode: Int): String? =
        episodes[episode.toString()]?.takeIf { it.isNotBlank() }?.let { base + it }
}

@Singleton
class AniListMetadataClient @Inject constructor(
    @AnimeOkHttp private val client: OkHttpClient,
    private val json: Json
) {
    private data class CachedMeta(val value: AnimeMetadataInfo, val cachedAtMs: Long)
    private data class CachedKonoha(val bangumi: KonohaBangumiInfo?, val lili: KonohaXfdmCache?, val cachedAtMs: Long)

    private val metaCache = ConcurrentHashMap<Int, CachedMeta>()
    private val konohaCache = ConcurrentHashMap<Int, CachedKonoha>()
    private val rateMutex = Mutex()
    @Volatile private var nextSlotMs = 0L

    suspend fun getAnimeMetadata(anilistId: Int, fallbackTitle: String? = null): AnimeMetadataInfo {
        val now = System.currentTimeMillis()
        metaCache[anilistId]?.takeIf { now - it.cachedAtMs < META_TTL_MS }?.let { return it.value }

        val fetched = runCatching { fetchGraphQlMetadata(anilistId) }.getOrNull()
        if (fetched != null) {
            metaCache[anilistId] = CachedMeta(fetched, now)
            return fetched
        }
        return AnimeMetadataInfo(
            anilistId = anilistId,
            romajiTitle = fallbackTitle,
            englishTitle = fallbackTitle,
            userPreferredTitle = fallbackTitle
        )
    }

    suspend fun getKonohaXfdmData(anilistId: Int): Pair<KonohaBangumiInfo?, KonohaXfdmCache?> {
        val now = System.currentTimeMillis()
        konohaCache[anilistId]?.takeIf { now - it.cachedAtMs < KONOHA_TTL_MS }?.let {
            return it.bangumi to it.lili
        }
        val shard = anilistId / 1000
        val indexUrl = "$KONOHA_DATA_BASE/anime/$shard/$anilistId/index.json"
        val liliUrl = "$KONOHA_DATA_BASE/anime/$shard/$anilistId/lili.json"

        val bangumi = runCatching {
            val res = AnimeHttp.getRaw(client, indexUrl, mapOf("Accept" to "application/json"))
            if (!res.isSuccessful) return@runCatching null
            val root = json.parseToJsonElement(res.text) as? JsonObject ?: return@runCatching null
            val bObj = root["bangumi"] as? JsonObject ?: return@runCatching null
            json.decodeFromJsonElement(KonohaBangumiInfo.serializer(), bObj)
        }.getOrNull()

        val lili = runCatching {
            val res = AnimeHttp.getRaw(client, liliUrl, mapOf("Accept" to "application/json"))
            if (!res.isSuccessful) return@runCatching null
            json.decodeFromString(KonohaXfdmCache.serializer(), res.text)
        }.getOrNull()

        konohaCache[anilistId] = CachedKonoha(bangumi, lili, now)
        return bangumi to lili
    }

    private suspend fun fetchGraphQlMetadata(anilistId: Int): AnimeMetadataInfo? {
        awaitRateSlot()
        val body = buildJsonObject {
            put("query", MEDIA_QUERY)
            put("variables", buildJsonObject { put("id", anilistId) })
        }.toString()

        val req = Request.Builder()
            .url(ANILIST_GQL)
            .header("User-Agent", AnimeHttp.MOBILE_UA)
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody(AnimeHttp.JSON_MEDIA_TYPE))
            .build()

        val resp = AnimeHttp.execute(client, req)
        if (!resp.isSuccessful) return null
        val root = json.parseToJsonElement(resp.text) as? JsonObject ?: return null
        val media = (root["data"] as? JsonObject)?.get("Media") as? JsonObject ?: return null
        val titleObj = media["title"] as? JsonObject
        val synonyms = (media["synonyms"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val nextEp = ((media["nextAiringEpisode"] as? JsonObject)?.get("episode") as? JsonPrimitive)?.intOrNull
        val startYear = ((media["startDate"] as? JsonObject)?.get("year") as? JsonPrimitive)?.intOrNull
        val isAdult = (media["isAdult"] as? JsonPrimitive)?.contentOrNull == "true"

        return AnimeMetadataInfo(
            anilistId = media.intVal("id") ?: anilistId,
            malId = media.intVal("idMal"),
            romajiTitle = titleObj?.str("romaji"),
            englishTitle = titleObj?.str("english"),
            nativeTitle = titleObj?.str("native"),
            userPreferredTitle = titleObj?.str("userPreferred"),
            synonyms = synonyms,
            episodeCount = media.intVal("episodes"),
            nextAiringEpisode = nextEp,
            format = media.str("format"),
            status = media.str("status"),
            countryOfOrigin = media.str("countryOfOrigin"),
            seasonYear = media.intVal("seasonYear"),
            startYear = startYear,
            isAdult = isAdult
        )
    }

    private suspend fun awaitRateSlot() {
        val waitMs = rateMutex.withLock {
            val now = System.currentTimeMillis()
            val slot = maxOf(now, nextSlotMs)
            nextSlotMs = slot + 350L
            slot - now
        }
        if (waitMs > 0L) delay(waitMs)
    }

    private companion object {
        const val ANILIST_GQL = "https://graphql.anilist.co"
        const val KONOHA_DATA_BASE = "https://cdn.jsdelivr.net/gh/anilifecommunity/media-index@main/data"
        const val META_TTL_MS = 6L * 60L * 60L * 1000L
        const val KONOHA_TTL_MS = 6L * 60L * 60L * 1000L

        val MEDIA_QUERY = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                id
                idMal
                title { romaji english native userPreferred }
                synonyms
                episodes
                format
                status
                countryOfOrigin
                seasonYear
                isAdult
                nextAiringEpisode { episode }
                startDate { year }
              }
            }
        """.trimIndent()
    }
}
