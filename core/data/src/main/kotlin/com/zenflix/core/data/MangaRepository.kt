package com.zenflix.core.data

import com.zenflix.core.database.CachedBlobDao
import com.zenflix.core.database.CachedBlobEntity
import com.zenflix.core.database.MangaDao
import com.zenflix.core.database.MangaProgressEntity
import com.zenflix.core.database.MangaSavedEntity
import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaChapter
import com.zenflix.core.model.MangaChapterPages
import com.zenflix.core.model.MangaDetail
import com.zenflix.core.model.MangaLanguageCatalog
import com.zenflix.core.model.MangaProgress
import com.zenflix.core.model.MangaProviderCatalog
import com.zenflix.core.model.MangaSavedItem
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.network.manga.MangaProviderRegistry
import com.zenflix.core.network.manga.MangaSourceProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MangaRepository @Inject constructor(
    private val registry: MangaProviderRegistry,
    private val mangaDao: MangaDao,
    private val cacheDao: CachedBlobDao,
    private val json: Json
) {

    fun eligibleProviders(disabledIds: Set<String>, allowAdult: Boolean): List<MangaSourceProvider> =
        MangaProviderCatalog.eligibleProviders(disabledIds, allowAdult)
            .mapNotNull { registry.find(it.id) }

    suspend fun popular(
        page: Int,
        disabledIds: Set<String>,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT
    ): List<MangaCard> = aggregate(eligibleProviders(disabledIds, allowAdult)) { provider ->
        provider.popular(page, allowAdult, preferredLanguage)
    }

    suspend fun latest(
        page: Int,
        disabledIds: Set<String>,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT
    ): List<MangaCard> = aggregate(eligibleProviders(disabledIds, allowAdult)) { provider ->
        provider.latest(page, allowAdult, preferredLanguage)
    }

    suspend fun search(
        query: String,
        page: Int,
        disabledIds: Set<String>,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT
    ): List<MangaCard> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return aggregate(eligibleProviders(disabledIds, allowAdult)) { provider ->
            provider.search(q, page, allowAdult, preferredLanguage)
        }
    }

    suspend fun discover(
        filter: MangaSearchFilter,
        query: String,
        page: Int,
        disabledIds: Set<String>,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT
    ): List<MangaCard> = aggregate(eligibleProviders(disabledIds, allowAdult)) { provider ->
        provider.discover(filter, query.trim(), page, allowAdult, preferredLanguage)
    }

    suspend fun getDetail(
        card: MangaCard,
        allowAdult: Boolean,
        preferredLanguage: String = MangaLanguageCatalog.DEFAULT,
        fallbackIfEmpty: Boolean = true
    ): MangaDetail = withContext(Dispatchers.IO) {
        val normalizedLang = MangaLanguageCatalog.normalize(preferredLanguage)
        val modeTag = if (fallbackIfEmpty) "auto" else "strict"
        val cacheKey = "manga_detail:${card.key}:$normalizedLang:$modeTag"
        val cachedBlob = cacheDao.get(cacheKey)
        val cached = cachedBlob?.let { blob ->
            runCatching { json.decodeFromString<MangaDetail>(blob.payloadJson) }.getOrNull()
        }
        val now = System.currentTimeMillis()
        if (cached != null && now - cachedBlob.updatedAt < DETAIL_TTL_MS) {
            return@withContext cached
        }
        val provider = registry.find(card.providerId)
            ?: error("Unknown manga source: ${card.providerId}")
        runCatching { provider.getDetail(card, allowAdult, normalizedLang, fallbackIfEmpty) }.fold(
            onSuccess = { detail ->
                cacheDao.put(
                    CachedBlobEntity(
                        cacheKey = cacheKey,
                        payloadJson = json.encodeToString(detail),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                detail
            },
            onFailure = { error -> cached ?: throw error }
        )
    }

    suspend fun getPages(chapter: MangaChapter): MangaChapterPages = withContext(Dispatchers.IO) {
        val cacheKey = "manga_pages:${chapter.key}"
        val cachedBlob = cacheDao.get(cacheKey)
        val cached = cachedBlob?.let { blob ->
            runCatching { json.decodeFromString<MangaChapterPages>(blob.payloadJson) }.getOrNull()
        }
        val now = System.currentTimeMillis()
        if (cached != null && now - cachedBlob.updatedAt < PAGES_TTL_MS) {
            return@withContext cached
        }
        val provider = registry.find(chapter.providerId)
            ?: error("Unknown manga source: ${chapter.providerId}")
        runCatching { provider.getPages(chapter) }.fold(
            onSuccess = { pages ->
                cacheDao.put(
                    CachedBlobEntity(
                        cacheKey = cacheKey,
                        payloadJson = json.encodeToString(pages),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                pages
            },
            onFailure = { error -> cached ?: throw error }
        )
    }

    fun observeProgress(profileId: String): Flow<List<MangaProgress>> =
        mangaDao.observeProgress(profileId)
            .map { rows -> rows.mapNotNull { it.toProgressModel() } }
            .flowOn(Dispatchers.Default)

    fun observeSaved(profileId: String): Flow<List<MangaSavedItem>> =
        mangaDao.observeSaved(profileId)
            .map { rows -> rows.mapNotNull { it.toSavedModel() } }
            .flowOn(Dispatchers.Default)

    suspend fun getProgress(profileId: String, mangaKey: String): MangaProgress? =
        mangaDao.getProgress(profileId, mangaKey)?.toProgressModel()

    suspend fun saveProgress(
        profileId: String,
        manga: MangaCard,
        chapter: MangaChapter,
        pageIndex: Int,
        scrollOffset: Int = 0,
        pageCount: Int = 0
    ) {
        val snapshot = json.encodeToString(manga)
        mangaDao.upsertProgress(
            MangaProgressEntity(
                profileId = profileId,
                mangaKey = manga.key,
                chapterId = chapter.sourceId,
                chapterTitle = chapter.title,
                pageIndex = pageIndex.coerceAtLeast(0),
                scrollOffset = scrollOffset.coerceAtLeast(0),
                pageCount = pageCount.coerceAtLeast(0),
                updatedAt = System.currentTimeMillis(),
                mangaSnapshotJson = snapshot
            )
        )
    }

    suspend fun clearProgress(profileId: String, mangaKey: String) {
        mangaDao.deleteProgress(profileId, mangaKey)
    }

    suspend fun clearAllProgress(profileId: String) {
        mangaDao.clearProgress(profileId)
    }

    suspend fun toggleSaved(profileId: String, manga: MangaCard): Boolean {
        val existing = mangaDao.getSavedItem(profileId, manga.key)
        return if (existing != null) {
            mangaDao.deleteSaved(profileId, manga.key)
            false
        } else {
            mangaDao.upsertSaved(
                MangaSavedEntity(
                    profileId = profileId,
                    mangaKey = manga.key,
                    savedAt = System.currentTimeMillis(),
                    mangaSnapshotJson = json.encodeToString(manga)
                )
            )
            true
        }
    }

    suspend fun removeSaved(profileId: String, mangaKey: String) {
        mangaDao.deleteSaved(profileId, mangaKey)
    }

    private suspend fun aggregate(
        providers: List<MangaSourceProvider>,
        fetch: suspend (MangaSourceProvider) -> List<MangaCard>
    ): List<MangaCard> {
        if (providers.isEmpty()) return emptyList()
        val results = coroutineScope {
            providers.map { provider ->
                async { runCatching { fetch(provider) } }
            }.awaitAll()
        }
        if (results.all { it.isFailure }) {
            throw results.firstNotNullOfOrNull { it.exceptionOrNull() }
                ?: IllegalStateException("All manga sources failed")
        }
        return interleave(results.mapNotNull { it.getOrNull() })
    }

    private fun interleave(lists: List<List<MangaCard>>): List<MangaCard> {
        val out = ArrayList<MangaCard>()
        val seen = HashSet<String>()
        var index = 0
        while (true) {
            var added = false
            for (list in lists) {
                if (index < list.size) {
                    val card = list[index]
                    if (seen.add(card.key)) out += card
                    added = true
                }
            }
            if (!added) break
            index++
        }
        return out
    }

    private fun MangaProgressEntity.toProgressModel(): MangaProgress? {
        val manga = runCatching { json.decodeFromString<MangaCard>(mangaSnapshotJson) }.getOrNull()
            ?: return null
        return MangaProgress(
            profileId = profileId,
            mangaKey = mangaKey,
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            pageIndex = pageIndex,
            scrollOffset = scrollOffset,
            pageCount = pageCount,
            updatedAt = updatedAt,
            manga = manga
        )
    }

    private fun MangaSavedEntity.toSavedModel(): MangaSavedItem? {
        val manga = runCatching { json.decodeFromString<MangaCard>(mangaSnapshotJson) }.getOrNull()
            ?: return null
        return MangaSavedItem(
            profileId = profileId,
            mangaKey = mangaKey,
            savedAt = savedAt,
            manga = manga
        )
    }

    private companion object {
        const val DETAIL_TTL_MS = 6 * 60 * 60 * 1000L
        const val PAGES_TTL_MS = 15 * 60 * 1000L
    }
}
