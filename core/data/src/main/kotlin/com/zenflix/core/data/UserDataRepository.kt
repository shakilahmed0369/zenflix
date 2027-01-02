package com.zenflix.core.data

import com.zenflix.core.database.BookmarkDao
import com.zenflix.core.database.BookmarkEntity
import com.zenflix.core.database.CustomListDao
import com.zenflix.core.database.CustomListEntity
import com.zenflix.core.database.CustomListItemEntity
import com.zenflix.core.database.LibraryDao
import com.zenflix.core.database.LibraryItemEntity
import com.zenflix.core.database.ProfileDao
import com.zenflix.core.database.ProfileEntity
import com.zenflix.core.database.RatingReviewDao
import com.zenflix.core.database.RatingReviewEntity
import com.zenflix.core.database.SearchHistoryDao
import com.zenflix.core.database.SearchHistoryEntity
import com.zenflix.core.database.ShowPrefDao
import com.zenflix.core.database.ShowPrefEntity
import com.zenflix.core.database.WatchHistoryEntity
import com.zenflix.core.database.WatchProgressDao
import com.zenflix.core.database.WatchProgressEntity
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.CustomList
import com.zenflix.core.model.LibraryEntry
import com.zenflix.core.model.LibraryFolder
import com.zenflix.core.model.LocalBackupBundle
import com.zenflix.core.model.PlaybackBookmark
import com.zenflix.core.model.ShowPlaybackPref
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.TitleReviewRating
import com.zenflix.core.model.UserProfile
import com.zenflix.core.model.WatchProgress
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class WatchHistoryEntry(
    val id: Long,
    val titleId: String,
    val episodeKey: String,
    val watchedAt: Long,
    val percent: Int,
    val titleSnapshot: TitleCard?
)

@Singleton
class UserDataRepository @Inject constructor(
    private val profileDao: ProfileDao,
    private val progressDao: WatchProgressDao,
    private val libraryDao: LibraryDao,
    private val customListDao: CustomListDao,
    private val ratingDao: RatingReviewDao,
    private val showPrefDao: ShowPrefDao,
    private val bookmarkDao: BookmarkDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val json: Json
) {
    fun observeContinueWatching(profileId: String): Flow<List<WatchProgress>> =
        combine(
            progressDao.observeContinueWatching(profileId),
            libraryDao.observeAll(profileId)
        ) { rows, libraryRows ->
            val doneIds = libraryRows.mapNotNullTo(HashSet()) { item ->
                if (LibraryFolder.fromKey(item.folder) == LibraryFolder.DONE) item.titleId else null
            }
            selectContinueWatching(rows.map { it.toModel() }, doneTitleIds = doneIds)
        }

    fun observeProgressForTitle(profileId: String, titleId: String): Flow<List<WatchProgress>> =
        progressDao.observeProgressForTitle(profileId, titleId).map { rows -> rows.map { it.toModel() } }

    fun observeHistory(profileId: String): Flow<List<WatchHistoryEntry>> =
        progressDao.observeHistory(profileId).map { rows ->
            rows.map {
                WatchHistoryEntry(
                    id = it.id,
                    titleId = it.titleId,
                    episodeKey = it.episodeKey,
                    watchedAt = it.watchedAt,
                    percent = it.percent,
                    titleSnapshot = decodeSnapshot(it.titleSnapshotJson)
                )
            }
        }

    fun observeLibrary(profileId: String): Flow<List<LibraryEntry>> =
        libraryDao.observeAll(profileId).map { rows -> rows.map { it.toModel() } }

    fun observeLibraryItem(profileId: String, titleId: String): Flow<LibraryEntry?> =
        libraryDao.observeItem(profileId, titleId).map { it?.toModel() }

    fun observeCustomLists(profileId: String): Flow<List<CustomList>> =
        customListDao.observeLists(profileId).map { lists ->
            lists.map { listEntity ->
                val items = customListDao.getListItems(listEntity.id)
                CustomList(
                    id = listEntity.id,
                    profileId = listEntity.profileId,
                    name = listEntity.name,
                    itemIds = items.map { it.titleId },
                    updatedAt = listEntity.updatedAt
                )
            }
        }

    fun observeCustomListSnapshots(listId: String): Flow<List<TitleCard>> =
        customListDao.observeListItems(listId).map { items ->
            items.mapNotNull { decodeSnapshot(it.titleSnapshotJson) }
        }

    fun observeRating(profileId: String, titleId: String): Flow<TitleReviewRating?> =
        ratingDao.observeForTitle(profileId, titleId).map { it?.toModel() }

    fun observeAllRatings(profileId: String): Flow<List<TitleReviewRating>> =
        ratingDao.observeAll(profileId).map { list -> list.map { it.toModel() } }

    fun observeShowPref(profileId: String, titleId: String): Flow<ShowPlaybackPref?> =
        showPrefDao.observe(profileId, titleId).map { it?.toModel() }

    fun observeBookmarks(profileId: String, titleId: String, episodeKey: String): Flow<List<PlaybackBookmark>> =
        bookmarkDao.observeBookmarks(profileId, titleId, episodeKey).map { list -> list.map { it.toModel() } }

    fun observeRecentSearches(profileId: String): Flow<List<String>> =
        searchHistoryDao.observeRecent(profileId).map { list -> list.map { it.query } }

    suspend fun getSavedPositionMs(profileId: String, titleId: String, episodeKey: String): Long =
        progressDao.getProgress(profileId, titleId, episodeKey)?.let {
            if (it.isCompleted) 0L else it.positionMs
        } ?: 0L

    suspend fun savePlaybackProgress(
        profileId: String,
        title: TitleCard,
        episodeKey: String,
        positionMs: Long,
        durationMs: Long,
        recordHistory: Boolean = false
    ) {
        if (durationMs <= 0L) return
        val existing = progressDao.getProgress(profileId, title.id, episodeKey)
        if (existing == null && positionMs < 5_000L && positionMs < durationMs * 0.01f) return

        val completed = (positionMs.toFloat() / durationMs) >= 0.92f
        val now = System.currentTimeMillis()
        val isBareFallback = title.poster == null && title.backdrop == null && title.title == title.id
        val snapshot = if (isBareFallback && existing?.titleSnapshotJson != null) {
            existing.titleSnapshotJson
        } else {
            encodeSnapshot(title)
        }

        progressDao.upsert(
            WatchProgressEntity(
                profileId = profileId,
                titleId = title.id,
                episodeKey = episodeKey,
                positionMs = if (completed) durationMs else positionMs,
                durationMs = durationMs,
                isCompleted = completed,
                updatedAt = now,
                titleSnapshotJson = snapshot
            )
        )

        if (recordHistory) {
            val pct = ((positionMs * 100L) / durationMs).toInt().coerceIn(0, 100)
            progressDao.insertHistory(
                WatchHistoryEntity(
                    profileId = profileId,
                    titleId = title.id,
                    episodeKey = episodeKey,
                    watchedAt = now,
                    percent = if (completed) 100 else pct,
                    titleSnapshotJson = snapshot
                )
            )
        }

        // Auto-promote library folder (Plan -> Watching -> Done for movies)
        val lib = libraryDao.getItem(profileId, title.id)
        if (lib != null) {
            val currentFolder = LibraryFolder.fromKey(lib.folder)
            if (!completed && currentFolder == LibraryFolder.PLAN) {
                libraryDao.upsert(lib.copy(folder = LibraryFolder.WATCHING.key, updatedAt = now))
            } else if (completed && !title.isSeries && (currentFolder == LibraryFolder.PLAN || currentFolder == LibraryFolder.WATCHING)) {
                libraryDao.upsert(lib.copy(folder = LibraryFolder.DONE.key, updatedAt = now))
            }
        }
    }

    suspend fun markEpisodeWatched(
        profileId: String,
        title: TitleCard,
        episodeKey: String,
        watched: Boolean
    ) {
        if (!watched) {
            progressDao.deleteEpisode(profileId, title.id, episodeKey)
            return
        }
        val now = System.currentTimeMillis()
        val snapshot = encodeSnapshot(title)
        progressDao.upsert(
            WatchProgressEntity(
                profileId = profileId,
                titleId = title.id,
                episodeKey = episodeKey,
                positionMs = 1L,
                durationMs = 1L,
                isCompleted = true,
                updatedAt = now,
                titleSnapshotJson = snapshot
            )
        )
        progressDao.insertHistory(
            WatchHistoryEntity(
                profileId = profileId,
                titleId = title.id,
                episodeKey = episodeKey,
                watchedAt = now,
                percent = 100,
                titleSnapshotJson = snapshot
            )
        )
    }

    suspend fun setLibraryFolder(profileId: String, title: TitleCard, folder: LibraryFolder) {
        val now = System.currentTimeMillis()
        val existing = libraryDao.getItem(profileId, title.id)
        libraryDao.upsert(
            LibraryItemEntity(
                profileId = profileId,
                titleId = title.id,
                folder = folder.key,
                addedAt = existing?.addedAt ?: now,
                updatedAt = now,
                titleSnapshotJson = encodeSnapshot(title)
            )
        )
    }

    suspend fun removeFromLibrary(profileId: String, titleId: String) {
        libraryDao.remove(profileId, titleId)
    }

    suspend fun createCustomList(profileId: String, name: String): String {
        val id = UUID.randomUUID().toString().take(8)
        customListDao.upsertList(
            CustomListEntity(
                id = id,
                profileId = profileId,
                name = name.trim().take(40).ifBlank { "My List" },
                updatedAt = System.currentTimeMillis()
            )
        )
        return id
    }

    suspend fun deleteCustomList(listId: String) {
        customListDao.clearListItems(listId)
        customListDao.deleteList(listId)
    }

    suspend fun addToCustomList(listId: String, title: TitleCard) {
        val existing = customListDao.getListItems(listId)
        if (existing.any { it.titleId == title.id }) return
        customListDao.upsertItem(
            CustomListItemEntity(
                listId = listId,
                titleId = title.id,
                position = existing.size,
                titleSnapshotJson = encodeSnapshot(title)
            )
        )
    }

    suspend fun removeFromCustomList(listId: String, titleId: String) {
        customListDao.removeItem(listId, titleId)
    }

    suspend fun toggleLike(profileId: String, titleId: String) {
        val existing = ratingDao.observeForTitle(profileId, titleId).first()
        val now = System.currentTimeMillis()
        ratingDao.upsert(
            RatingReviewEntity(
                profileId = profileId,
                titleId = titleId,
                liked = !(existing?.liked ?: false),
                score = existing?.score,
                note = existing?.note.orEmpty(),
                updatedAt = now
            )
        )
    }

    suspend fun saveRatingAndNote(profileId: String, titleId: String, score: Int?, note: String) {
        val existing = ratingDao.observeForTitle(profileId, titleId).first()
        ratingDao.upsert(
            RatingReviewEntity(
                profileId = profileId,
                titleId = titleId,
                liked = existing?.liked ?: (score != null && score >= 7),
                score = score?.coerceIn(1, 10),
                note = note.trim().take(2000),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun getShowPref(profileId: String, titleId: String): ShowPlaybackPref? =
        showPrefDao.get(profileId, titleId)?.toModel()

    suspend fun saveShowPref(pref: ShowPlaybackPref) {
        showPrefDao.upsert(
            ShowPrefEntity(
                profileId = pref.profileId,
                titleId = pref.titleId,
                preferredSeason = pref.preferredSeason,
                preferredAudioLang = pref.preferredAudioLang,
                preferredSubLang = pref.preferredSubLang,
                preferredSecondarySubLang = pref.preferredSecondarySubLang,
                preferredServerName = pref.preferredServerName,
                playbackRate = pref.playbackRate,
                aspectMode = pref.aspectMode.name,
                subtitleDelayMs = pref.subtitleDelayMs
            )
        )
    }

    suspend fun addBookmark(profileId: String, titleId: String, episodeKey: String, positionMs: Long, label: String = "") {
        bookmarkDao.insert(
            BookmarkEntity(
                profileId = profileId,
                titleId = titleId,
                episodeKey = episodeKey,
                positionMs = positionMs,
                label = label
            )
        )
    }

    suspend fun deleteBookmark(id: Long) {
        bookmarkDao.deleteById(id)
    }

    suspend fun addSearchQuery(profileId: String, query: String) {
        val q = query.trim()
        if (q.length < 2) return
        searchHistoryDao.upsert(SearchHistoryEntity(profileId, q, System.currentTimeMillis()))
    }

    suspend fun removeSearchQuery(profileId: String, query: String) {
        searchHistoryDao.delete(profileId, query)
    }

    suspend fun clearHistory(profileId: String) {
        progressDao.clearHistory(profileId)
    }

    suspend fun exportBackupJson(): String {
        val profiles = profileDao.getAllProfiles().map {
            UserProfile(it.id, it.name, it.avatarHue, it.kidMaxAge, !it.pinHash.isNullOrBlank(), it.createdAt)
        }
        val progress = progressDao.getAll().map { it.toModel() }
        val library = libraryDao.getAllRaw().map { it.toModel() }
        val lists = customListDao.getAllLists().map { listEntity ->
            CustomList(
                id = listEntity.id,
                profileId = listEntity.profileId,
                name = listEntity.name,
                itemIds = customListDao.getListItems(listEntity.id).map { it.titleId },
                updatedAt = listEntity.updatedAt
            )
        }
        val ratings = ratingDao.getAllRaw().map { it.toModel() }
        val bookmarks = bookmarkDao.getAllRaw().map { it.toModel() }

        return json.encodeToString(
            LocalBackupBundle(
                exportedAt = System.currentTimeMillis(),
                profiles = profiles,
                progress = progress,
                library = library,
                customLists = lists,
                ratings = ratings,
                bookmarks = bookmarks
            )
        )
    }

    suspend fun importBackupJson(rawJson: String) {
        val bundle = json.decodeFromString<LocalBackupBundle>(rawJson)
        bundle.profiles.forEach { p ->
            if (profileDao.getProfile(p.id) == null) {
                profileDao.upsert(
                    ProfileEntity(
                        id = p.id,
                        name = p.name,
                        avatarHue = p.avatarHue,
                        kidMaxAge = p.kidMaxAge,
                        pinHash = null,
                        createdAt = p.createdAt
                    )
                )
            }
        }
        bundle.progress.forEach { wp ->
            progressDao.upsert(
                WatchProgressEntity(
                    profileId = wp.profileId,
                    titleId = wp.titleId,
                    episodeKey = wp.episodeKey,
                    positionMs = wp.positionMs,
                    durationMs = wp.durationMs,
                    isCompleted = wp.isCompleted,
                    updatedAt = wp.updatedAt,
                    titleSnapshotJson = wp.titleSnapshot?.let(::encodeSnapshot)
                )
            )
        }
        bundle.library.forEach { le ->
            libraryDao.upsert(
                LibraryItemEntity(
                    profileId = le.profileId,
                    titleId = le.titleId,
                    folder = le.folder.key,
                    addedAt = le.addedAt,
                    updatedAt = le.updatedAt,
                    titleSnapshotJson = le.titleSnapshot?.let(::encodeSnapshot)
                )
            )
        }
        bundle.customLists.forEach { cl ->
            customListDao.upsertList(CustomListEntity(cl.id, cl.profileId, cl.name, cl.updatedAt))
            cl.itemIds.forEachIndexed { idx, tid ->
                customListDao.upsertItem(CustomListItemEntity(cl.id, tid, idx, null))
            }
        }
        bundle.ratings.forEach { r ->
            ratingDao.upsert(RatingReviewEntity(r.profileId, r.titleId, r.liked, r.score, r.note, r.updatedAt))
        }
        bundle.bookmarks.forEach { b ->
            bookmarkDao.insert(BookmarkEntity(profileId = b.profileId, titleId = b.titleId, episodeKey = b.episodeKey, positionMs = b.positionMs, label = b.label))
        }
    }

    suspend fun getTasteSeeds(profileId: String, limit: Int = 8): List<Pair<String, Int>> {
        val progress = progressDao.getAllForProfile(profileId)
            .sortedByDescending { it.updatedAt }
            .take(limit)
            .map { it.titleId to 2 }
        if (progress.isNotEmpty()) return progress
        return libraryDao.observeAll(profileId).first().take(limit).map { it.titleId to 1 }
    }

    suspend fun refreshTitleSnapshotIfBare(profileId: String, title: TitleCard) {
        if (title.poster == null && title.backdrop == null && title.title == title.id) return
        val encoded = encodeSnapshot(title)
        val rows = progressDao.observeProgressForTitle(profileId, title.id).first()
        for (row in rows) {
            val snap = decodeSnapshot(row.titleSnapshotJson)
            if (snap == null || (snap.poster == null && snap.backdrop == null && snap.title == snap.id)) {
                progressDao.upsert(row.copy(titleSnapshotJson = encoded))
            }
        }
    }

    private fun encodeSnapshot(card: TitleCard): String = json.encodeToString(card)

    private fun decodeSnapshot(raw: String?): TitleCard? =
        raw?.let { runCatching { json.decodeFromString<TitleCard>(it) }.getOrNull() }

    private fun WatchProgressEntity.toModel() = WatchProgress(
        profileId = profileId,
        titleId = titleId,
        episodeKey = episodeKey,
        positionMs = positionMs,
        durationMs = durationMs,
        isCompleted = isCompleted,
        updatedAt = updatedAt,
        titleSnapshot = decodeSnapshot(titleSnapshotJson)
    )

    private fun LibraryItemEntity.toModel() = LibraryEntry(
        profileId = profileId,
        titleId = titleId,
        folder = LibraryFolder.fromKey(folder),
        addedAt = addedAt,
        updatedAt = updatedAt,
        titleSnapshot = decodeSnapshot(titleSnapshotJson)
    )

    private fun RatingReviewEntity.toModel() = TitleReviewRating(
        profileId = profileId,
        titleId = titleId,
        liked = liked,
        score = score,
        note = note,
        updatedAt = updatedAt
    )

    private fun ShowPrefEntity.toModel() = ShowPlaybackPref(
        profileId = profileId,
        titleId = titleId,
        preferredSeason = preferredSeason,
        preferredAudioLang = preferredAudioLang,
        preferredSubLang = preferredSubLang,
        preferredSecondarySubLang = preferredSecondarySubLang,
        preferredServerName = preferredServerName,
        playbackRate = playbackRate,
        aspectMode = runCatching { AspectMode.valueOf(aspectMode) }.getOrDefault(AspectMode.FIT),
        subtitleDelayMs = subtitleDelayMs
    )

    private fun BookmarkEntity.toModel() = PlaybackBookmark(
        id = id,
        profileId = profileId,
        titleId = titleId,
        episodeKey = episodeKey,
        positionMs = positionMs,
        label = label
    )

    companion object {
        /**
         * Reduces raw watch-progress rows into one Continue Watching entry per title:
         * keeps the most recently updated row per title, hides finished movies and DONE titles,
         * and retains recently completed series episodes (`durationMs > 1L`) so shows do not
         * disappear between episodes.
         */
        fun selectContinueWatching(
            rows: List<WatchProgress>,
            doneTitleIds: Set<String> = emptySet(),
            limit: Int = 30
        ): List<WatchProgress> {
            if (rows.isEmpty()) return emptyList()
            val latestByTitle = LinkedHashMap<String, WatchProgress>()
            for (row in rows.sortedByDescending { it.updatedAt }) {
                if (row.titleId !in latestByTitle) {
                    latestByTitle[row.titleId] = row
                }
            }
            return latestByTitle.values
                .filter { entry ->
                    if (entry.titleId in doneTitleIds) return@filter false
                    val isMovie = entry.episodeKey == "m"
                    if (isMovie) {
                        !entry.isCompleted && entry.positionMs > 0L
                    } else {
                        (!entry.isCompleted && entry.positionMs > 0L) ||
                            (entry.isCompleted && entry.durationMs > 1L)
                    }
                }
                .take(limit)
        }
    }
}
