package com.zenflix.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY createdAt ASC")
    suspend fun getAllProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id LIMIT 1")
    suspend fun getProfile(id: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface WatchProgressDao {
    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND isCompleted = 0 AND positionMs > 0 ORDER BY updatedAt DESC LIMIT 30")
    fun observeContinueWatching(profileId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND titleId = :titleId")
    fun observeProgressForTitle(profileId: String, titleId: String): Flow<List<WatchProgressEntity>>

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId AND titleId = :titleId AND episodeKey = :episodeKey LIMIT 1")
    suspend fun getProgress(profileId: String, titleId: String, episodeKey: String): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress WHERE profileId = :profileId")
    suspend fun getAllForProfile(profileId: String): List<WatchProgressEntity>

    @Query("SELECT * FROM watch_progress")
    suspend fun getAll(): List<WatchProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId AND titleId = :titleId AND episodeKey = :episodeKey")
    suspend fun deleteEpisode(profileId: String, titleId: String, episodeKey: String)

    @Query("DELETE FROM watch_progress WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: WatchHistoryEntity)

    @Query("SELECT * FROM watch_history_log WHERE profileId = :profileId ORDER BY watchedAt DESC LIMIT 200")
    fun observeHistory(profileId: String): Flow<List<WatchHistoryEntity>>

    @Query("DELETE FROM watch_history_log WHERE profileId = :profileId")
    suspend fun clearHistory(profileId: String)
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM library_items WHERE profileId = :profileId ORDER BY updatedAt DESC")
    fun observeAll(profileId: String): Flow<List<LibraryItemEntity>>

    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND titleId = :titleId LIMIT 1")
    fun observeItem(profileId: String, titleId: String): Flow<LibraryItemEntity?>

    @Query("SELECT * FROM library_items WHERE profileId = :profileId AND titleId = :titleId LIMIT 1")
    suspend fun getItem(profileId: String, titleId: String): LibraryItemEntity?

    @Query("SELECT * FROM library_items")
    suspend fun getAllRaw(): List<LibraryItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: LibraryItemEntity)

    @Query("DELETE FROM library_items WHERE profileId = :profileId AND titleId = :titleId")
    suspend fun remove(profileId: String, titleId: String)

    @Query("DELETE FROM library_items WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface CustomListDao {
    @Query("SELECT * FROM custom_lists WHERE profileId = :profileId ORDER BY updatedAt DESC")
    fun observeLists(profileId: String): Flow<List<CustomListEntity>>

    @Query("SELECT * FROM custom_lists")
    suspend fun getAllLists(): List<CustomListEntity>

    @Query("SELECT * FROM custom_list_items WHERE listId = :listId ORDER BY position ASC")
    fun observeListItems(listId: String): Flow<List<CustomListItemEntity>>

    @Query("SELECT * FROM custom_list_items WHERE listId = :listId ORDER BY position ASC")
    suspend fun getListItems(listId: String): List<CustomListItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertList(list: CustomListEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItem(item: CustomListItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(items: List<CustomListItemEntity>)

    @Query("DELETE FROM custom_list_items WHERE listId = :listId AND titleId = :titleId")
    suspend fun removeItem(listId: String, titleId: String)

    @Query("DELETE FROM custom_list_items WHERE listId = :listId")
    suspend fun clearListItems(listId: String)

    @Query("DELETE FROM custom_lists WHERE id = :listId")
    suspend fun deleteList(listId: String)

    @Query("DELETE FROM custom_lists WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface RatingReviewDao {
    @Query("SELECT * FROM ratings_reviews WHERE profileId = :profileId ORDER BY updatedAt DESC")
    fun observeAll(profileId: String): Flow<List<RatingReviewEntity>>

    @Query("SELECT * FROM ratings_reviews WHERE profileId = :profileId AND titleId = :titleId LIMIT 1")
    fun observeForTitle(profileId: String, titleId: String): Flow<RatingReviewEntity?>

    @Query("SELECT * FROM ratings_reviews")
    suspend fun getAllRaw(): List<RatingReviewEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: RatingReviewEntity)

    @Query("DELETE FROM ratings_reviews WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface ShowPrefDao {
    @Query("SELECT * FROM show_preferences WHERE profileId = :profileId AND titleId = :titleId LIMIT 1")
    suspend fun get(profileId: String, titleId: String): ShowPrefEntity?

    @Query("SELECT * FROM show_preferences WHERE profileId = :profileId AND titleId = :titleId LIMIT 1")
    fun observe(profileId: String, titleId: String): Flow<ShowPrefEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ShowPrefEntity)

    @Query("DELETE FROM show_preferences WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE profileId = :profileId AND titleId = :titleId AND episodeKey = :episodeKey ORDER BY positionMs ASC")
    fun observeBookmarks(profileId: String, titleId: String, episodeKey: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getAllRaw(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE titleId = :titleId AND episodeKey = :episodeKey AND status = 'COMPLETED' LIMIT 1")
    suspend fun getCompleted(titleId: String, episodeKey: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface CachedBlobDao {
    @Query("SELECT * FROM cached_blobs WHERE cacheKey = :key LIMIT 1")
    suspend fun get(key: String): CachedBlobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(entity: CachedBlobEntity)

    @Query("DELETE FROM cached_blobs WHERE updatedAt < :olderThanMs")
    suspend fun pruneOlderThan(olderThanMs: Long)
}

@Dao
interface SearchHistoryDao {
    @Query("SELECT * FROM search_history WHERE profileId = :profileId ORDER BY searchedAt DESC LIMIT 20")
    fun observeRecent(profileId: String): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE profileId = :profileId AND query = :query")
    suspend fun delete(profileId: String, query: String)

    @Query("DELETE FROM search_history WHERE profileId = :profileId")
    suspend fun clearProfile(profileId: String)
}

@Dao
interface MangaDao {
    @Query("SELECT * FROM manga_progress WHERE profileId = :profileId ORDER BY updatedAt DESC LIMIT 30")
    fun observeProgress(profileId: String): Flow<List<MangaProgressEntity>>

    @Query("SELECT * FROM manga_progress WHERE profileId = :profileId AND mangaKey = :mangaKey LIMIT 1")
    suspend fun getProgress(profileId: String, mangaKey: String): MangaProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(entity: MangaProgressEntity)

    @Query("DELETE FROM manga_progress WHERE profileId = :profileId AND mangaKey = :mangaKey")
    suspend fun deleteProgress(profileId: String, mangaKey: String)

    @Query("DELETE FROM manga_progress WHERE profileId = :profileId")
    suspend fun clearProgress(profileId: String)

    @Query("SELECT * FROM manga_saved WHERE profileId = :profileId ORDER BY savedAt DESC")
    fun observeSaved(profileId: String): Flow<List<MangaSavedEntity>>

    @Query("SELECT * FROM manga_saved WHERE profileId = :profileId AND mangaKey = :mangaKey LIMIT 1")
    fun observeSavedItem(profileId: String, mangaKey: String): Flow<MangaSavedEntity?>

    @Query("SELECT * FROM manga_saved WHERE profileId = :profileId AND mangaKey = :mangaKey LIMIT 1")
    suspend fun getSavedItem(profileId: String, mangaKey: String): MangaSavedEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSaved(entity: MangaSavedEntity)

    @Query("DELETE FROM manga_saved WHERE profileId = :profileId AND mangaKey = :mangaKey")
    suspend fun deleteSaved(profileId: String, mangaKey: String)

    @Query("DELETE FROM manga_saved WHERE profileId = :profileId")
    suspend fun clearSaved(profileId: String)
}
