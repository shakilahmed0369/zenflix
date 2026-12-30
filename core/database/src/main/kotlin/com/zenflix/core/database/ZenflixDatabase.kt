package com.zenflix.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        WatchProgressEntity::class,
        WatchHistoryEntity::class,
        LibraryItemEntity::class,
        CustomListEntity::class,
        CustomListItemEntity::class,
        RatingReviewEntity::class,
        ShowPrefEntity::class,
        BookmarkEntity::class,
        DownloadEntity::class,
        CachedBlobEntity::class,
        SearchHistoryEntity::class,
        MangaProgressEntity::class,
        MangaSavedEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class ZenflixDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun watchProgressDao(): WatchProgressDao
    abstract fun libraryDao(): LibraryDao
    abstract fun customListDao(): CustomListDao
    abstract fun ratingReviewDao(): RatingReviewDao
    abstract fun showPrefDao(): ShowPrefDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun downloadDao(): DownloadDao
    abstract fun cachedBlobDao(): CachedBlobDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun mangaDao(): MangaDao
}
