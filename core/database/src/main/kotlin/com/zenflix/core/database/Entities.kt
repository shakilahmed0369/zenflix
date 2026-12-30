package com.zenflix.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val avatarHue: Int,
    val kidMaxAge: Int? = null,
    val pinHash: String? = null,
    val createdAt: Long
)

@Entity(
    tableName = "watch_progress",
    primaryKeys = ["profileId", "titleId", "episodeKey"]
)
data class WatchProgressEntity(
    val profileId: String,
    val titleId: String,
    val episodeKey: String,
    val positionMs: Long,
    val durationMs: Long,
    val isCompleted: Boolean,
    val updatedAt: Long,
    val titleSnapshotJson: String? = null
)

@Entity(tableName = "watch_history_log")
data class WatchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: String,
    val titleId: String,
    val episodeKey: String,
    val watchedAt: Long,
    val percent: Int,
    val titleSnapshotJson: String? = null
)

@Entity(
    tableName = "library_items",
    primaryKeys = ["profileId", "titleId"]
)
data class LibraryItemEntity(
    val profileId: String,
    val titleId: String,
    val folder: String,
    val addedAt: Long,
    val updatedAt: Long,
    val titleSnapshotJson: String? = null
)

@Entity(tableName = "custom_lists")
data class CustomListEntity(
    @PrimaryKey val id: String,
    val profileId: String,
    val name: String,
    val updatedAt: Long
)

@Entity(
    tableName = "custom_list_items",
    primaryKeys = ["listId", "titleId"]
)
data class CustomListItemEntity(
    val listId: String,
    val titleId: String,
    val position: Int,
    val titleSnapshotJson: String? = null
)

@Entity(
    tableName = "ratings_reviews",
    primaryKeys = ["profileId", "titleId"]
)
data class RatingReviewEntity(
    val profileId: String,
    val titleId: String,
    val liked: Boolean,
    val score: Int? = null,
    val note: String = "",
    val updatedAt: Long
)

@Entity(
    tableName = "show_preferences",
    primaryKeys = ["profileId", "titleId"]
)
data class ShowPrefEntity(
    val profileId: String,
    val titleId: String,
    val preferredSeason: Int = 1,
    val preferredAudioLang: String? = null,
    val preferredSubLang: String? = null,
    val preferredSecondarySubLang: String? = null,
    val preferredServerName: String? = null,
    val playbackRate: Float = 1.0f,
    val aspectMode: String = "FIT",
    val subtitleDelayMs: Long = 0L
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: String,
    val titleId: String,
    val episodeKey: String,
    val positionMs: Long,
    val label: String
)

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val titleId: String,
    val episodeKey: String,
    val titleName: String,
    val posterUrl: String?,
    val fileName: String,
    val sourceUrl: String,
    val localPath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: String,
    val audioTagsJson: String,
    val createdAt: Long
)

@Entity(tableName = "cached_blobs")
data class CachedBlobEntity(
    @PrimaryKey val cacheKey: String,
    val payloadJson: String,
    val updatedAt: Long
)

@Entity(
    tableName = "search_history",
    primaryKeys = ["profileId", "query"]
)
data class SearchHistoryEntity(
    val profileId: String,
    val query: String,
    val searchedAt: Long
)

@Entity(
    tableName = "manga_progress",
    primaryKeys = ["profileId", "mangaKey"]
)
data class MangaProgressEntity(
    val profileId: String,
    val mangaKey: String,
    val chapterId: String,
    val chapterTitle: String,
    val pageIndex: Int,
    val scrollOffset: Int,
    val pageCount: Int,
    val updatedAt: Long,
    val mangaSnapshotJson: String
)

@Entity(
    tableName = "manga_saved",
    primaryKeys = ["profileId", "mangaKey"]
)
data class MangaSavedEntity(
    val profileId: String,
    val mangaKey: String,
    val savedAt: Long,
    val mangaSnapshotJson: String
)
