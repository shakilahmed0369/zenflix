package com.zenflix.core.database.di

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.zenflix.core.database.BookmarkDao
import com.zenflix.core.database.CachedBlobDao
import com.zenflix.core.database.CustomListDao
import com.zenflix.core.database.DownloadDao
import com.zenflix.core.database.LibraryDao
import com.zenflix.core.database.MangaDao
import com.zenflix.core.database.ProfileDao
import com.zenflix.core.database.RatingReviewDao
import com.zenflix.core.database.SearchHistoryDao
import com.zenflix.core.database.ShowPrefDao
import com.zenflix.core.database.WatchProgressDao
import com.zenflix.core.database.ZenflixDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `manga_progress` (" +
                    "`profileId` TEXT NOT NULL, `mangaKey` TEXT NOT NULL, " +
                    "`chapterId` TEXT NOT NULL, `chapterTitle` TEXT NOT NULL, " +
                    "`pageIndex` INTEGER NOT NULL, `scrollOffset` INTEGER NOT NULL, " +
                    "`pageCount` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                    "`mangaSnapshotJson` TEXT NOT NULL, " +
                    "PRIMARY KEY(`profileId`, `mangaKey`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `manga_saved` (" +
                    "`profileId` TEXT NOT NULL, `mangaKey` TEXT NOT NULL, " +
                    "`savedAt` INTEGER NOT NULL, `mangaSnapshotJson` TEXT NOT NULL, " +
                    "PRIMARY KEY(`profileId`, `mangaKey`))"
            )
        }
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ZenflixDatabase =
        Room.databaseBuilder(context, ZenflixDatabase::class.java, "zenflix.db")
            .addMigrations(MIGRATION_1_2)
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun provideProfileDao(db: ZenflixDatabase): ProfileDao = db.profileDao()
    @Provides fun provideWatchProgressDao(db: ZenflixDatabase): WatchProgressDao = db.watchProgressDao()
    @Provides fun provideLibraryDao(db: ZenflixDatabase): LibraryDao = db.libraryDao()
    @Provides fun provideCustomListDao(db: ZenflixDatabase): CustomListDao = db.customListDao()
    @Provides fun provideRatingReviewDao(db: ZenflixDatabase): RatingReviewDao = db.ratingReviewDao()
    @Provides fun provideShowPrefDao(db: ZenflixDatabase): ShowPrefDao = db.showPrefDao()
    @Provides fun provideBookmarkDao(db: ZenflixDatabase): BookmarkDao = db.bookmarkDao()
    @Provides fun provideDownloadDao(db: ZenflixDatabase): DownloadDao = db.downloadDao()
    @Provides fun provideCachedBlobDao(db: ZenflixDatabase): CachedBlobDao = db.cachedBlobDao()
    @Provides fun provideSearchHistoryDao(db: ZenflixDatabase): SearchHistoryDao = db.searchHistoryDao()
    @Provides fun provideMangaDao(db: ZenflixDatabase): MangaDao = db.mangaDao()
}
