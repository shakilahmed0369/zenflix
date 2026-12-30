package com.zenflix.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LibraryFolder(val key: String, val label: String) {
    PLAN("plan", "Plan to watch"),
    WATCHING("watching", "Watching"),
    DONE("done", "Completed"),
    HOLD("hold", "On hold"),
    DROPPED("dropped", "Dropped");

    companion object {
        fun fromKey(key: String?): LibraryFolder =
            entries.firstOrNull { it.key == key } ?: PLAN
    }
}

@Serializable
enum class AspectMode(val label: String) {
    FIT("Fit"),
    FILL("Fill"),
    ZOOM("Zoom"),
    STRETCH("Stretch")
}

@Serializable
enum class LiteGraphicsMode(val label: String) {
    AUTO("Auto"),
    LITE("Lite (Fast)"),
    FULL("Full")
}

@Serializable
data class UserProfile(
    val id: String,
    val name: String,
    val avatarHue: Int,
    val kidMaxAge: Int? = null,
    val hasPin: Boolean = false,
    val createdAt: Long = 0L
) {
    val isKids: Boolean get() = kidMaxAge != null && kidMaxAge > 0
}

@Serializable
data class WatchProgress(
    val profileId: String,
    val titleId: String,
    val episodeKey: String, // "m" or "s1e1"
    val positionMs: Long,
    val durationMs: Long,
    val isCompleted: Boolean,
    val updatedAt: Long,
    val titleSnapshot: TitleCard? = null
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    val remainingMinutes: Int
        get() = ((durationMs - positionMs).coerceAtLeast(0L) / 60_000L).toInt().coerceAtLeast(1)
}

@Serializable
data class LibraryEntry(
    val profileId: String,
    val titleId: String,
    val folder: LibraryFolder,
    val addedAt: Long,
    val updatedAt: Long,
    val titleSnapshot: TitleCard? = null
)

@Serializable
data class CustomList(
    val id: String,
    val profileId: String,
    val name: String,
    val itemIds: List<String> = emptyList(),
    val updatedAt: Long = 0L
)

@Serializable
data class TitleReviewRating(
    val profileId: String,
    val titleId: String,
    val liked: Boolean = false,
    val score: Int? = null, // 1..10
    val note: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class CaptionStylePrefs(
    val fontSizeSp: Float = 18f,
    val textColorHex: String = "#FFFFFF",
    val backgroundOpacity: Float = 0.55f,
    val edgeStyle: Int = 1, // 0=none, 1=shadow, 2=outline
    val bottomPaddingDp: Int = 24,
    val showOnReplay: Boolean = false,
    val showWhenMuted: Boolean = true
)

@Serializable
data class PlayerSettingsPrefs(
    val defaultAudioLang: String = "en",
    val defaultSubLang: String = "en",
    val preferDubForAnime: Boolean = false,
    val autoSkipIntro: Boolean = false,
    val autoSkipCredits: Boolean = false,
    val autoPlayNext: Boolean = true,
    val defaultSpeed: Float = 1.0f,
    val defaultAspectMode: AspectMode = AspectMode.FIT,
    val captionStyle: CaptionStylePrefs = CaptionStylePrefs(),
    val liteGraphicsMode: LiteGraphicsMode = LiteGraphicsMode.AUTO,
    val spoilerGuardEnabled: Boolean = false,
    val episodeRowsMode: Boolean = false,
    val disabledAnimeProviders: Set<String> = emptySet(),
    val preferredAnimeProvider: String? = null,
    val allowAdultAnimeSources: Boolean = false,
    val kartoonsAccountToken: String = "",
    val riftFirebaseApiKey: String = "",
    val disabledMangaProviders: Set<String> = emptySet(),
    val allowAdultMangaSources: Boolean = false,
    val preferredMangaLanguage: String = "en",
    val mangaReaderMode: MangaReaderMode = MangaReaderMode.AUTO,
    val mangaPagedRtl: Boolean = false
)

@Serializable
data class ShowPlaybackPref(
    val profileId: String,
    val titleId: String,
    val preferredSeason: Int = 1,
    val preferredAudioLang: String? = null,
    val preferredSubLang: String? = null,
    val preferredSecondarySubLang: String? = null,
    val preferredServerName: String? = null,
    val playbackRate: Float = 1.0f,
    val aspectMode: AspectMode = AspectMode.FIT,
    val subtitleDelayMs: Long = 0L
)

@Serializable
data class PlaybackBookmark(
    val id: Long = 0L,
    val profileId: String,
    val titleId: String,
    val episodeKey: String,
    val positionMs: Long,
    val label: String = ""
)

@Serializable
enum class DownloadStatus {
    QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED
}

@Serializable
data class DownloadItem(
    val id: String,
    val titleId: String,
    val episodeKey: String,
    val titleName: String,
    val posterUrl: String?,
    val fileName: String,
    val sourceUrl: String,
    val localPath: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: DownloadStatus,
    val audioTags: List<String> = emptyList(),
    val createdAt: Long = 0L
) {
    val progressPercent: Int
        get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
}

@Serializable
data class BrowseFilter(
    val type: String = "",
    val cat: String = "",
    val genre: String = "",
    val year: String = "",
    val minRating: String = "",
    val len: String = "",
    val country: String = "",
    val lang: String = "",
    val service: String = "",
    val status: String = "",
    val award: String = "",
    val letter: String = "",
    val topic: String = "",
    val sort: String = "popular",
    val playableOnly: Boolean = true,
    val query: String = ""
)

@Serializable
data class LocalBackupBundle(
    val version: Int = 1,
    val exportedAt: Long,
    val profiles: List<UserProfile>,
    val progress: List<WatchProgress>,
    val library: List<LibraryEntry>,
    val customLists: List<CustomList>,
    val ratings: List<TitleReviewRating>,
    val bookmarks: List<PlaybackBookmark>
)
