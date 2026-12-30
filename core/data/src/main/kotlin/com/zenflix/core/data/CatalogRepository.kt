package com.zenflix.core.data

import com.zenflix.core.database.CachedBlobDao
import com.zenflix.core.database.CachedBlobEntity
import com.zenflix.core.model.BrowseFilter
import com.zenflix.core.model.BrowseResponse
import com.zenflix.core.model.CatalogInfo
import com.zenflix.core.model.DirectFileEntry
import com.zenflix.core.model.FranchiseDetail
import com.zenflix.core.model.FranchiseSummary
import com.zenflix.core.model.HomeFeed
import com.zenflix.core.model.IndexPayload
import com.zenflix.core.model.LikeResponse
import com.zenflix.core.model.NamesPayload
import com.zenflix.core.model.NextUpResponse
import com.zenflix.core.model.ScheduleEntry
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleDetailBundle
import com.zenflix.core.model.TonightResponse
import com.zenflix.core.model.UserProfile
import com.zenflix.core.network.FlicxApiClient
import com.zenflix.core.network.anime.OnePaceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CatalogRepository @Inject constructor(
    private val api: FlicxApiClient,
    private val cacheDao: CachedBlobDao,
    private val json: Json,
    private val onePaceProvider: OnePaceProvider
) {
    private val indexMutex = Mutex()
    private var memoryIndex: IndexPayload? = null
    private var memoryNames: NamesPayload? = null

    suspend fun getCachedHomeFeed(): HomeFeed? = withContext(Dispatchers.IO) {
        val blob = cacheDao.get("home_feed") ?: return@withContext null
        runCatching { json.decodeFromString<HomeFeed>(blob.payloadJson) }.getOrNull()
    }

    suspend fun refreshHomeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        val feed = api.getHomeFeed()
        cacheDao.put(
            CachedBlobEntity(
                cacheKey = "home_feed",
                payloadJson = json.encodeToString(feed),
                updatedAt = System.currentTimeMillis()
            )
        )
        feed
    }

    suspend fun getCatalogInfo(): CatalogInfo = api.getCatalogInfo()

    suspend fun browse(filter: BrowseFilter, offset: Int = 0, size: Int = 40): BrowseResponse =
        api.browse(filter, offset, size)

    suspend fun warmLocalSearchIndex() {
        if (memoryIndex != null) return
        withContext(Dispatchers.IO) {
            indexMutex.withLock {
                if (memoryIndex != null) return@withLock
                val cached = cacheDao.get("search_index")
                if (cached != null && System.currentTimeMillis() - cached.updatedAt < 24 * 3600_000L) {
                    memoryIndex = runCatching { json.decodeFromString<IndexPayload>(cached.payloadJson) }.getOrNull()
                }
                val cachedNames = cacheDao.get("search_names")
                if (cachedNames != null && System.currentTimeMillis() - cachedNames.updatedAt < 24 * 3600_000L) {
                    memoryNames = runCatching { json.decodeFromString<NamesPayload>(cachedNames.payloadJson) }.getOrNull()
                }
                if (memoryIndex == null) {
                    runCatching {
                        val (idx, names) = api.getIndexAndNames()
                        memoryIndex = idx
                        memoryNames = names
                        cacheDao.put(CachedBlobEntity("search_index", json.encodeToString(idx), System.currentTimeMillis()))
                        if (names != null) {
                            cacheDao.put(CachedBlobEntity("search_names", json.encodeToString(names), System.currentTimeMillis()))
                        }
                    }
                }
            }
        }
    }

    suspend fun searchInstantLocal(
        query: String,
        profile: UserProfile,
        allowAdultAnime: Boolean = false
    ): List<TitleCard> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        warmLocalSearchIndex()
        val idx = memoryIndex ?: return emptyList()
        val names = memoryNames?.p.orEmpty()
        val localMatches = withContext(Dispatchers.Default) {
            val matches = ArrayList<TitleCard>(64)
            val rows = idx.rows
            for (i in rows.indices) {
                val card = rows[i]
                if (card.title.contains(q, ignoreCase = true)) {
                    matches.add(card)
                } else if (i < names.size && names[i].contains(q, ignoreCase = true)) {
                    val personMatch = names[i].split('|').firstOrNull { it.contains(q, ignoreCase = true) }
                    if (personMatch != null) {
                        matches.add(card.copy(why = listOf("p", personMatch)))
                    }
                }
            }
            filterForProfile(matches, profile, allowAdultAnime).take(60)
        }
        return if (OnePaceProvider.matchesQuery(q)) {
            val paceCard = runCatching { onePaceProvider.buildTitleCard() }.getOrNull()
            if (paceCard != null) listOf(paceCard) + localMatches else localMatches
        } else {
            localMatches
        }
    }

    suspend fun getIndexGenres(): List<String> {
        warmLocalSearchIndex()
        return memoryIndex?.genres.orEmpty()
    }

    suspend fun searchRemote(
        query: String,
        offset: Int = 0,
        size: Int = 40,
        filter: BrowseFilter? = null
    ): BrowseResponse {
        val resp = api.search(query, offset, size, includePeople = true, filter = filter)
        if (offset == 0 && OnePaceProvider.matchesQuery(query)) {
            val paceCard = runCatching { onePaceProvider.buildTitleCard() }.getOrNull()
            if (paceCard != null && resp.items.none { it.id == OnePaceProvider.SYNTHETIC_ID }) {
                return resp.copy(items = listOf(paceCard) + resp.items, total = resp.total + 1)
            }
        }
        return resp
    }

    suspend fun getTitleDetail(id: String): TitleDetailBundle = withContext(Dispatchers.IO) {
        if (id == OnePaceProvider.SYNTHETIC_ID) {
            return@withContext onePaceProvider.buildTitleDetailBundle()
        }
        val key = "title_$id"
        val cached = cacheDao.get(key)
        if (cached != null && System.currentTimeMillis() - cached.updatedAt < 30 * 60_000L) {
            runCatching { json.decodeFromString<TitleDetailBundle>(cached.payloadJson) }.getOrNull()?.let {
                return@withContext it
            }
        }
        val bundle = api.getTitleDetailBundle(id)
        cacheDao.put(CachedBlobEntity(key, json.encodeToString(bundle), System.currentTimeMillis()))
        bundle
    }

    suspend fun getRows(ids: List<String>): List<TitleCard> =
        if (ids.isEmpty()) emptyList() else api.getRows(ids).rows

    suspend fun getRecommendations(seeds: List<Pair<String, Int>>): LikeResponse =
        api.getLike(seeds)

    suspend fun getNextUp(id: String, profile: UserProfile): NextUpResponse =
        api.getNext(id, kidAge = profile.kidMaxAge)

    suspend fun getTonightPicks(
        mood: String,
        maxMinutes: Int?,
        seedIds: List<Pair<String, Int>>,
        listIds: List<String>
    ): TonightResponse = api.getTonight(mood, maxMinutes, seedIds, listIds)

    suspend fun getSchedule(): List<ScheduleEntry> = withContext(Dispatchers.IO) {
        val cached = cacheDao.get("schedule_blob")
        if (cached != null && System.currentTimeMillis() - cached.updatedAt < 3 * 3600_000L) {
            runCatching { json.decodeFromString<List<ScheduleEntry>>(cached.payloadJson) }.getOrNull()?.let {
                return@withContext it
            }
        }
        val list = api.getSchedule()
        cacheDao.put(CachedBlobEntity("schedule_blob", json.encodeToString(list), System.currentTimeMillis()))
        list
    }

    suspend fun getFranchises(): List<FranchiseSummary> = api.getFranchises()

    suspend fun getFranchiseDetail(slug: String): FranchiseDetail = api.getFranchiseDetail(slug)

    suspend fun getPersonFilmography(personId: String): Pair<String, List<TitleCard>> =
        api.getPersonFilmography(personId)

    suspend fun getDirectFiles(titleId: String): List<DirectFileEntry> =
        api.getDirectFilesByTitleId(titleId)

    suspend fun getDirectFilesAtDirectory(dirUrl: String): List<DirectFileEntry> =
        api.getDirectFilesAtDirectory(dirUrl)

    fun filterForProfile(
        items: List<TitleCard>,
        profile: UserProfile,
        allowAdultAnime: Boolean = false
    ): List<TitleCard> {
        val adultGenreIdx = memoryIndex?.genres?.indexOfFirst {
            it.equals("Adult", ignoreCase = true) ||
                it.equals("Hentai", ignoreCase = true) ||
                it.equals("Erotica", ignoreCase = true)
        } ?: -1
        val maxAge = profile.kidMaxAge
        return items.filter { card ->
            val hasAdultTag = card.isAdultContent || (adultGenreIdx >= 0 && adultGenreIdx in card.genreIndices)
            if (maxAge != null) {
                val age = card.age ?: 0
                age in 1..maxAge && !hasAdultTag
            } else if (!allowAdultAnime && card.isAnime && hasAdultTag) {
                false
            } else {
                true
            }
        }
    }
}
