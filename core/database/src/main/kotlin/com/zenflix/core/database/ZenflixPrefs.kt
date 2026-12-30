package com.zenflix.core.database

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zenflix.core.model.AspectMode
import com.zenflix.core.model.CaptionStylePrefs
import com.zenflix.core.model.LiteGraphicsMode
import com.zenflix.core.model.MangaReaderMode
import com.zenflix.core.model.PlayerSettingsPrefs
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.zenflixDataStore: DataStore<Preferences> by preferencesDataStore(name = "zenflix_prefs")

@Singleton
class ZenflixPrefs @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private object Keys {
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val DEFAULT_AUDIO_LANG = stringPreferencesKey("default_audio_lang")
        val DEFAULT_SUB_LANG = stringPreferencesKey("default_sub_lang")
        val PREFER_DUB_ANIME = booleanPreferencesKey("prefer_dub_anime")
        val AUTO_SKIP_INTRO = booleanPreferencesKey("auto_skip_intro")
        val AUTO_SKIP_CREDITS = booleanPreferencesKey("auto_skip_credits")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val DEFAULT_SPEED = floatPreferencesKey("default_speed")
        val DEFAULT_ASPECT = stringPreferencesKey("default_aspect")
        val CAPTION_FONT_SP = floatPreferencesKey("caption_font_sp")
        val CAPTION_COLOR_HEX = stringPreferencesKey("caption_color_hex")
        val CAPTION_BG_OPACITY = floatPreferencesKey("caption_bg_opacity")
        val CAPTION_EDGE_STYLE = intPreferencesKey("caption_edge_style")
        val CAPTION_PADDING_DP = intPreferencesKey("caption_padding_dp")
        val CAPTION_ON_REPLAY = booleanPreferencesKey("caption_on_replay")
        val CAPTION_WHEN_MUTED = booleanPreferencesKey("caption_when_muted")
        val LITE_GRAPHICS = stringPreferencesKey("lite_graphics")
        val SPOILER_GUARD = booleanPreferencesKey("spoiler_guard")
        val EPISODE_ROWS = booleanPreferencesKey("episode_rows")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val SKIPPED_UPDATE_TAG = stringPreferencesKey("skipped_update_tag")
        val DISABLED_ANIME_PROVIDERS = stringSetPreferencesKey("disabled_anime_providers")
        val PREFERRED_ANIME_PROVIDER = stringPreferencesKey("preferred_anime_provider")
        val ALLOW_ADULT_ANIME_SOURCES = booleanPreferencesKey("allow_adult_anime_sources")
        val KARTOONS_ACCOUNT_TOKEN = stringPreferencesKey("kartoons_account_token")
        val RIFT_FIREBASE_API_KEY = stringPreferencesKey("rift_firebase_api_key")
        val DISABLED_MANGA_PROVIDERS = stringSetPreferencesKey("disabled_manga_providers")
        val ALLOW_ADULT_MANGA_SOURCES = booleanPreferencesKey("allow_adult_manga_sources")
        val PREFERRED_MANGA_LANGUAGE = stringPreferencesKey("preferred_manga_language")
        val MANGA_LANGUAGE_OVERRIDES = stringSetPreferencesKey("manga_language_overrides")
        val MANGA_READER_MODE = stringPreferencesKey("manga_reader_mode")
        val MANGA_PAGED_RTL = booleanPreferencesKey("manga_paged_rtl")
    }

    val lastUpdateCheckMs: Flow<Long> = context.zenflixDataStore.data.map {
        it[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    val skippedUpdateTag: Flow<String?> = context.zenflixDataStore.data.map {
        it[Keys.SKIPPED_UPDATE_TAG]?.takeIf { tag -> tag.isNotBlank() }
    }

    val activeProfileId: Flow<String> = context.zenflixDataStore.data.map {
        it[Keys.ACTIVE_PROFILE_ID] ?: "main"
    }

    val settings: Flow<PlayerSettingsPrefs> = context.zenflixDataStore.data.map { prefs ->
        PlayerSettingsPrefs(
            defaultAudioLang = prefs[Keys.DEFAULT_AUDIO_LANG] ?: "en",
            defaultSubLang = prefs[Keys.DEFAULT_SUB_LANG] ?: "en",
            preferDubForAnime = prefs[Keys.PREFER_DUB_ANIME] ?: false,
            autoSkipIntro = prefs[Keys.AUTO_SKIP_INTRO] ?: false,
            autoSkipCredits = prefs[Keys.AUTO_SKIP_CREDITS] ?: false,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            defaultSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
            defaultAspectMode = runCatching {
                AspectMode.valueOf(prefs[Keys.DEFAULT_ASPECT] ?: AspectMode.FIT.name)
            }.getOrDefault(AspectMode.FIT),
            captionStyle = CaptionStylePrefs(
                fontSizeSp = prefs[Keys.CAPTION_FONT_SP] ?: 18f,
                textColorHex = prefs[Keys.CAPTION_COLOR_HEX] ?: "#FFFFFF",
                backgroundOpacity = prefs[Keys.CAPTION_BG_OPACITY] ?: 0.55f,
                edgeStyle = prefs[Keys.CAPTION_EDGE_STYLE] ?: 1,
                bottomPaddingDp = prefs[Keys.CAPTION_PADDING_DP] ?: 24,
                showOnReplay = prefs[Keys.CAPTION_ON_REPLAY] ?: false,
                showWhenMuted = prefs[Keys.CAPTION_WHEN_MUTED] ?: true
            ),
            liteGraphicsMode = runCatching {
                LiteGraphicsMode.valueOf(prefs[Keys.LITE_GRAPHICS] ?: LiteGraphicsMode.AUTO.name)
            }.getOrDefault(LiteGraphicsMode.AUTO),
            spoilerGuardEnabled = prefs[Keys.SPOILER_GUARD] ?: false,
            episodeRowsMode = prefs[Keys.EPISODE_ROWS] ?: false,
            disabledAnimeProviders = prefs[Keys.DISABLED_ANIME_PROVIDERS] ?: emptySet(),
            preferredAnimeProvider = prefs[Keys.PREFERRED_ANIME_PROVIDER]?.takeIf { it.isNotBlank() },
            allowAdultAnimeSources = prefs[Keys.ALLOW_ADULT_ANIME_SOURCES] ?: false,
            kartoonsAccountToken = prefs[Keys.KARTOONS_ACCOUNT_TOKEN] ?: "",
            riftFirebaseApiKey = prefs[Keys.RIFT_FIREBASE_API_KEY] ?: "",
            disabledMangaProviders = prefs[Keys.DISABLED_MANGA_PROVIDERS] ?: emptySet(),
            allowAdultMangaSources = prefs[Keys.ALLOW_ADULT_MANGA_SOURCES] ?: false,
            preferredMangaLanguage = com.zenflix.core.model.MangaLanguageCatalog.normalize(prefs[Keys.PREFERRED_MANGA_LANGUAGE]),
            mangaReaderMode = MangaReaderMode.fromKey(prefs[Keys.MANGA_READER_MODE]),
            mangaPagedRtl = prefs[Keys.MANGA_PAGED_RTL] ?: false
        )
    }

    suspend fun setActiveProfileId(profileId: String) {
        context.zenflixDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
    }

    suspend fun getMangaLanguageOverride(profileId: String, mangaKey: String): String? {
        val prefix = "$profileId|$mangaKey="
        val entries = context.zenflixDataStore.data.first()[Keys.MANGA_LANGUAGE_OVERRIDES] ?: emptySet()
        val raw = entries.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix)
        return raw?.takeIf { it.isNotBlank() }?.let { com.zenflix.core.model.MangaLanguageCatalog.normalize(it) }
    }

    suspend fun setMangaLanguageOverride(profileId: String, mangaKey: String, language: String?) {
        val prefix = "$profileId|$mangaKey="
        context.zenflixDataStore.edit { prefs ->
            val current = prefs[Keys.MANGA_LANGUAGE_OVERRIDES] ?: emptySet()
            val filtered = current.filterNot { it.startsWith(prefix) }.toMutableSet()
            if (!language.isNullOrBlank()) {
                filtered += "$prefix${com.zenflix.core.model.MangaLanguageCatalog.normalize(language)}"
            }
            prefs[Keys.MANGA_LANGUAGE_OVERRIDES] = filtered
        }
    }

    suspend fun markUpdateChecked(timestampMs: Long) {
        context.zenflixDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setSkippedUpdateTag(tag: String?) {
        context.zenflixDataStore.edit { prefs ->
            if (tag.isNullOrBlank()) {
                prefs.remove(Keys.SKIPPED_UPDATE_TAG)
            } else {
                prefs[Keys.SKIPPED_UPDATE_TAG] = tag
            }
        }
    }

    suspend fun updateSettings(transform: (PlayerSettingsPrefs) -> PlayerSettingsPrefs) {
        context.zenflixDataStore.edit { prefs ->
            val current = PlayerSettingsPrefs(
                defaultAudioLang = prefs[Keys.DEFAULT_AUDIO_LANG] ?: "en",
                defaultSubLang = prefs[Keys.DEFAULT_SUB_LANG] ?: "en",
                preferDubForAnime = prefs[Keys.PREFER_DUB_ANIME] ?: false,
                autoSkipIntro = prefs[Keys.AUTO_SKIP_INTRO] ?: false,
                autoSkipCredits = prefs[Keys.AUTO_SKIP_CREDITS] ?: false,
                autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
                defaultSpeed = prefs[Keys.DEFAULT_SPEED] ?: 1.0f,
                defaultAspectMode = runCatching {
                    AspectMode.valueOf(prefs[Keys.DEFAULT_ASPECT] ?: AspectMode.FIT.name)
                }.getOrDefault(AspectMode.FIT),
                captionStyle = CaptionStylePrefs(
                    fontSizeSp = prefs[Keys.CAPTION_FONT_SP] ?: 18f,
                    textColorHex = prefs[Keys.CAPTION_COLOR_HEX] ?: "#FFFFFF",
                    backgroundOpacity = prefs[Keys.CAPTION_BG_OPACITY] ?: 0.55f,
                    edgeStyle = prefs[Keys.CAPTION_EDGE_STYLE] ?: 1,
                    bottomPaddingDp = prefs[Keys.CAPTION_PADDING_DP] ?: 24,
                    showOnReplay = prefs[Keys.CAPTION_ON_REPLAY] ?: false,
                    showWhenMuted = prefs[Keys.CAPTION_WHEN_MUTED] ?: true
                ),
                liteGraphicsMode = runCatching {
                    LiteGraphicsMode.valueOf(prefs[Keys.LITE_GRAPHICS] ?: LiteGraphicsMode.AUTO.name)
                }.getOrDefault(LiteGraphicsMode.AUTO),
                spoilerGuardEnabled = prefs[Keys.SPOILER_GUARD] ?: false,
                episodeRowsMode = prefs[Keys.EPISODE_ROWS] ?: false,
                disabledAnimeProviders = prefs[Keys.DISABLED_ANIME_PROVIDERS] ?: emptySet(),
                preferredAnimeProvider = prefs[Keys.PREFERRED_ANIME_PROVIDER]?.takeIf { it.isNotBlank() },
                allowAdultAnimeSources = prefs[Keys.ALLOW_ADULT_ANIME_SOURCES] ?: false,
                kartoonsAccountToken = prefs[Keys.KARTOONS_ACCOUNT_TOKEN] ?: "",
                riftFirebaseApiKey = prefs[Keys.RIFT_FIREBASE_API_KEY] ?: "",
                disabledMangaProviders = prefs[Keys.DISABLED_MANGA_PROVIDERS] ?: emptySet(),
                allowAdultMangaSources = prefs[Keys.ALLOW_ADULT_MANGA_SOURCES] ?: false,
                preferredMangaLanguage = com.zenflix.core.model.MangaLanguageCatalog.normalize(prefs[Keys.PREFERRED_MANGA_LANGUAGE]),
                mangaReaderMode = MangaReaderMode.fromKey(prefs[Keys.MANGA_READER_MODE]),
                mangaPagedRtl = prefs[Keys.MANGA_PAGED_RTL] ?: false
            )
            val next = transform(current)
            prefs[Keys.DEFAULT_AUDIO_LANG] = next.defaultAudioLang
            prefs[Keys.DEFAULT_SUB_LANG] = next.defaultSubLang
            prefs[Keys.PREFER_DUB_ANIME] = next.preferDubForAnime
            prefs[Keys.AUTO_SKIP_INTRO] = next.autoSkipIntro
            prefs[Keys.AUTO_SKIP_CREDITS] = next.autoSkipCredits
            prefs[Keys.AUTO_PLAY_NEXT] = next.autoPlayNext
            prefs[Keys.DEFAULT_SPEED] = next.defaultSpeed
            prefs[Keys.DEFAULT_ASPECT] = next.defaultAspectMode.name
            prefs[Keys.CAPTION_FONT_SP] = next.captionStyle.fontSizeSp
            prefs[Keys.CAPTION_COLOR_HEX] = next.captionStyle.textColorHex
            prefs[Keys.CAPTION_BG_OPACITY] = next.captionStyle.backgroundOpacity
            prefs[Keys.CAPTION_EDGE_STYLE] = next.captionStyle.edgeStyle
            prefs[Keys.CAPTION_PADDING_DP] = next.captionStyle.bottomPaddingDp
            prefs[Keys.CAPTION_ON_REPLAY] = next.captionStyle.showOnReplay
            prefs[Keys.CAPTION_WHEN_MUTED] = next.captionStyle.showWhenMuted
            prefs[Keys.LITE_GRAPHICS] = next.liteGraphicsMode.name
            prefs[Keys.SPOILER_GUARD] = next.spoilerGuardEnabled
            prefs[Keys.EPISODE_ROWS] = next.episodeRowsMode
            prefs[Keys.DISABLED_ANIME_PROVIDERS] = next.disabledAnimeProviders
            if (next.preferredAnimeProvider.isNullOrBlank()) {
                prefs.remove(Keys.PREFERRED_ANIME_PROVIDER)
            } else {
                prefs[Keys.PREFERRED_ANIME_PROVIDER] = next.preferredAnimeProvider!!
            }
            prefs[Keys.ALLOW_ADULT_ANIME_SOURCES] = next.allowAdultAnimeSources
            prefs[Keys.KARTOONS_ACCOUNT_TOKEN] = next.kartoonsAccountToken
            prefs[Keys.RIFT_FIREBASE_API_KEY] = next.riftFirebaseApiKey
            prefs[Keys.DISABLED_MANGA_PROVIDERS] = next.disabledMangaProviders
            prefs[Keys.ALLOW_ADULT_MANGA_SOURCES] = next.allowAdultMangaSources
            prefs[Keys.PREFERRED_MANGA_LANGUAGE] = com.zenflix.core.model.MangaLanguageCatalog.normalize(next.preferredMangaLanguage)
            prefs[Keys.MANGA_READER_MODE] = next.mangaReaderMode.key
            prefs[Keys.MANGA_PAGED_RTL] = next.mangaPagedRtl
        }
    }
}
