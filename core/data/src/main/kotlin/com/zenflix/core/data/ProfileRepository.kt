package com.zenflix.core.data

import com.zenflix.core.database.BookmarkDao
import com.zenflix.core.database.CustomListDao
import com.zenflix.core.database.LibraryDao
import com.zenflix.core.database.MangaDao
import com.zenflix.core.database.ProfileDao
import com.zenflix.core.database.ProfileEntity
import com.zenflix.core.database.RatingReviewDao
import com.zenflix.core.database.SearchHistoryDao
import com.zenflix.core.database.ShowPrefDao
import com.zenflix.core.database.WatchProgressDao
import com.zenflix.core.database.ZenflixPrefs
import com.zenflix.core.model.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProfileRepository @Inject constructor(
    private val profileDao: ProfileDao,
    private val progressDao: WatchProgressDao,
    private val libraryDao: LibraryDao,
    private val customListDao: CustomListDao,
    private val ratingDao: RatingReviewDao,
    private val showPrefDao: ShowPrefDao,
    private val bookmarkDao: BookmarkDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val mangaDao: MangaDao,
    private val prefs: ZenflixPrefs
) {
    companion object {
        const val MAX_PROFILES = 5
        private val AVATAR_HUES = listOf(357, 38, 210, 285, 160, 330, 195, 100)
    }

    val profiles: Flow<List<UserProfile>> = profileDao.observeProfiles().map { list ->
        if (list.isEmpty()) {
            ensureDefaultProfile()
            emptyList()
        } else {
            list.map { it.toModel() }
        }
    }

    val activeProfile: Flow<UserProfile> = combine(
        profileDao.observeProfiles(),
        prefs.activeProfileId
    ) { list, activeId ->
        val entities = if (list.isEmpty()) listOf(ensureDefaultProfile()) else list
        val chosen = entities.firstOrNull { it.id == activeId } ?: entities.first()
        chosen.toModel()
    }

    suspend fun ensureDefaultProfile(): ProfileEntity {
        val existing = profileDao.getAllProfiles()
        if (existing.isNotEmpty()) return existing.first()
        val main = ProfileEntity(
            id = "main",
            name = "Me",
            avatarHue = AVATAR_HUES.first(),
            kidMaxAge = null,
            pinHash = null,
            createdAt = System.currentTimeMillis()
        )
        profileDao.upsert(main)
        prefs.setActiveProfileId("main")
        return main
    }

    suspend fun getActiveProfileSnapshot(): UserProfile = activeProfile.first()

    suspend fun createProfile(
        name: String,
        kidMaxAge: Int? = null,
        pin: String? = null
    ): UserProfile? {
        val existing = profileDao.getAllProfiles()
        if (existing.size >= MAX_PROFILES) return null
        val usedHues = existing.map { it.avatarHue }.toSet()
        val hue = AVATAR_HUES.firstOrNull { it !in usedHues } ?: AVATAR_HUES[existing.size % AVATAR_HUES.size]
        val entity = ProfileEntity(
            id = UUID.randomUUID().toString().take(8),
            name = name.trim().take(24).ifBlank { "Profile ${existing.size + 1}" },
            avatarHue = hue,
            kidMaxAge = kidMaxAge?.takeIf { it > 0 },
            pinHash = pin?.takeIf { it.isNotBlank() }?.let(::hashPin),
            createdAt = System.currentTimeMillis()
        )
        profileDao.upsert(entity)
        return entity.toModel()
    }

    suspend fun updateProfile(
        profileId: String,
        name: String? = null,
        avatarHue: Int? = null,
        kidMaxAge: Int? = null,
        clearKids: Boolean = false,
        newPin: String? = null
    ) {
        val existing = profileDao.getProfile(profileId) ?: return
        val updated = existing.copy(
            name = name?.trim()?.take(24)?.ifBlank { existing.name } ?: existing.name,
            avatarHue = avatarHue ?: existing.avatarHue,
            kidMaxAge = if (clearKids) null else (kidMaxAge ?: existing.kidMaxAge),
            pinHash = when {
                clearKids -> null
                !newPin.isNullOrBlank() -> hashPin(newPin)
                else -> existing.pinHash
            }
        )
        profileDao.upsert(updated)
    }

    suspend fun switchProfile(profileId: String) {
        if (profileDao.getProfile(profileId) != null) {
            prefs.setActiveProfileId(profileId)
        }
    }

    suspend fun verifyProfilePin(profileId: String, pin: String): Boolean {
        val entity = profileDao.getProfile(profileId) ?: return false
        val stored = entity.pinHash ?: return true
        return stored == hashPin(pin)
    }

    suspend fun deleteProfile(profileId: String): Boolean {
        val all = profileDao.getAllProfiles()
        if (all.size <= 1) return false
        profileDao.deleteById(profileId)
        progressDao.clearProfile(profileId)
        progressDao.clearHistory(profileId)
        libraryDao.clearProfile(profileId)
        customListDao.clearProfile(profileId)
        ratingDao.clearProfile(profileId)
        showPrefDao.clearProfile(profileId)
        bookmarkDao.clearProfile(profileId)
        searchHistoryDao.clearProfile(profileId)
        mangaDao.clearProgress(profileId)
        mangaDao.clearSaved(profileId)

        val activeId = prefs.activeProfileId.first()
        if (activeId == profileId) {
            val fallback = all.firstOrNull { it.id != profileId }?.id ?: "main"
            prefs.setActiveProfileId(fallback)
        }
        return true
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun ProfileEntity.toModel() = UserProfile(
        id = id,
        name = name,
        avatarHue = avatarHue,
        kidMaxAge = kidMaxAge,
        hasPin = !pinHash.isNullOrBlank(),
        createdAt = createdAt
    )
}
