package com.zenflix.core.database.di

import android.content.Context
import androidx.room.Room
import com.zenflix.core.database.BookmarkDao
import com.zenflix.core.database.CachedBlobDao
import com.zenflix.core.database.CustomListDao
import com.zenflix.core.database.DownloadDao
import com.zenflix.core.database.LibraryDao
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

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): ZenflixDatabase =
        Room.databaseBuilder(context, ZenflixDatabase::class.java, "zenflix.db")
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
}
