package com.zenflix.core.model

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class MangaSourceKind {
    API,
    SCRAPE
}

@Serializable
enum class MangaFormat(val label: String) {
    MANGA("Manga"),
    MANHWA("Manhwa"),
    MANHUA("Manhua"),
    UNKNOWN("Comic")
}

@Serializable
enum class MangaReaderMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    VERTICAL("vertical", "Webtoon"),
    PAGED("paged", "Paged");

    companion object {
        fun fromKey(key: String?): MangaReaderMode =
            entries.firstOrNull { it.key.equals(key, ignoreCase = true) } ?: AUTO
    }
}

@Serializable
data class MangaProviderDescriptor(
    val id: String,
    val label: String,
    val kind: MangaSourceKind,
    val language: String = "en",
    val formats: List<MangaFormat> = listOf(MangaFormat.MANGA, MangaFormat.MANHWA, MangaFormat.MANHUA),
    val adultOnly: Boolean = false,
    val supportsSearch: Boolean = true,
    val supportsPopular: Boolean = true,
    val supportsLatest: Boolean = true,
    val defaultPriorityRank: Int = Int.MAX_VALUE
)

@Serializable
data class MangaCard(
    val providerId: String,
    val sourceId: String,
    val title: String,
    val coverUrl: String? = null,
    val coverHeaders: Map<String, String> = emptyMap(),
    val author: String? = null,
    val status: String? = null,
    val format: MangaFormat = MangaFormat.UNKNOWN,
    val latestChapter: String? = null,
    val rating: Double? = null,
    val year: Int? = null,
    val tags: List<String> = emptyList()
) {
    val key: String get() = "$providerId:$sourceId"
    val providerLabel: String get() = MangaProviderCatalog.labelOf(providerId)
}

@Serializable
data class MangaChapter(
    val providerId: String,
    val sourceId: String,
    val title: String,
    val number: Double? = null,
    val numberLabel: String = "",
    val publishedAt: Long? = null,
    val pageCount: Int? = null,
    val scanlationGroup: String? = null,
    val language: String = "en"
) {
    val key: String get() = "$providerId:$sourceId"
}

@Serializable
data class MangaPage(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val width: Int? = null,
    val height: Int? = null,
    val fallbackUrls: List<String> = emptyList()
)

@Serializable
data class MangaChapterPages(
    val chapter: MangaChapter,
    val pages: List<MangaPage> = emptyList(),
    val prevChapterId: String? = null,
    val nextChapterId: String? = null
)

@Serializable
data class MangaDetail(
    val card: MangaCard,
    val description: String = "",
    val author: String? = null,
    val artist: String? = null,
    val genres: List<String> = emptyList(),
    val status: String? = null,
    val format: MangaFormat = MangaFormat.UNKNOWN,
    val year: Int? = null,
    val rating: Double? = null,
    val chapters: List<MangaChapter> = emptyList(),
    val related: List<MangaCard> = emptyList(),
    val availableLanguages: List<String> = emptyList()
)

@Serializable
data class MangaProgress(
    val profileId: String,
    val mangaKey: String,
    val chapterId: String,
    val chapterTitle: String,
    val pageIndex: Int = 0,
    val scrollOffset: Int = 0,
    val pageCount: Int = 0,
    val updatedAt: Long = 0L,
    val manga: MangaCard
) {
    val progressFraction: Float
        get() = if (pageCount > 0) {
            ((pageIndex + 1).toFloat() / pageCount.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

@Serializable
data class MangaSavedItem(
    val profileId: String,
    val mangaKey: String,
    val savedAt: Long,
    val manga: MangaCard
)

fun MangaReaderMode.resolvedFor(format: MangaFormat): MangaReaderMode = when (this) {
    MangaReaderMode.AUTO ->
        if (format == MangaFormat.MANHWA || format == MangaFormat.MANHUA) MangaReaderMode.VERTICAL else MangaReaderMode.PAGED
    else -> this
}

/**
 * Safe hex codec for passing manga/chapter keys through navigation route path arguments.
 * Provider/source ids may contain `:`, `/` and other characters that are unsafe in paths.
 */
object MangaKeyCodec {
    private const val HEX = "0123456789abcdef"

    fun encode(value: String): String {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val out = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            out.append(HEX[v ushr 4]).append(HEX[v and 0x0F])
        }
        return out.toString()
    }

    fun decode(encoded: String): String? {
        val value = encoded.trim()
        if (value.length % 2 != 0) return null
        val bytes = ByteArray(value.length / 2)
        for (i in bytes.indices) {
            val hi = HEX.indexOf(value[i * 2].lowercaseChar())
            val lo = HEX.indexOf(value[i * 2 + 1].lowercaseChar())
            if (hi < 0 || lo < 0) return null
            bytes[i] = ((hi shl 4) or lo).toByte()
        }
        return runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
    }
}

object MangaProviderCatalog {

    const val ADULT_CONTENT_TAG = "Adult"

    val all: List<MangaProviderDescriptor> = listOf(
        MangaProviderDescriptor(
            id = "mangadex",
            label = "MangaDex",
            kind = MangaSourceKind.API,
            language = "Multi",
            formats = listOf(MangaFormat.MANGA, MangaFormat.MANHWA, MangaFormat.MANHUA),
            defaultPriorityRank = 0
        ),
        MangaProviderDescriptor(
            id = "comix",
            label = "Comix",
            kind = MangaSourceKind.API,
            language = "Multi",
            formats = listOf(MangaFormat.MANGA, MangaFormat.MANHWA, MangaFormat.MANHUA),
            defaultPriorityRank = 5
        ),
        MangaProviderDescriptor(
            id = "asurascans",
            label = "Asura Scans",
            kind = MangaSourceKind.SCRAPE,
            language = "en",
            formats = listOf(MangaFormat.MANHWA, MangaFormat.MANHUA),
            defaultPriorityRank = 10
        ),
        MangaProviderDescriptor(
            id = "weebcentral",
            label = "Weeb Central",
            kind = MangaSourceKind.SCRAPE,
            language = "en",
            formats = listOf(MangaFormat.MANGA, MangaFormat.MANHWA, MangaFormat.MANHUA),
            defaultPriorityRank = 20
        ),
        MangaProviderDescriptor(
            id = "mangapill",
            label = "MangaPill",
            kind = MangaSourceKind.SCRAPE,
            language = "en",
            formats = listOf(MangaFormat.MANGA),
            defaultPriorityRank = 30
        ),
        MangaProviderDescriptor(
            id = "mangaread",
            label = "MangaRead",
            kind = MangaSourceKind.SCRAPE,
            language = "en",
            formats = listOf(MangaFormat.MANHWA, MangaFormat.MANHUA, MangaFormat.MANGA),
            defaultPriorityRank = 40
        )
    )

    private val byId = all.associateBy { it.id.lowercase() }

    fun find(id: String?): MangaProviderDescriptor? =
        id?.let { byId[it.lowercase()] }

    fun labelOf(id: String): String =
        find(id)?.label ?: id.replaceFirstChar { it.uppercase() }

    fun selectableProviders(includeAdult: Boolean): List<MangaProviderDescriptor> =
        all.filter { includeAdult || !it.adultOnly }
            .sortedWith(compareBy<MangaProviderDescriptor> { it.defaultPriorityRank }.thenBy { it.label })

    fun eligibleProviders(disabledIds: Set<String>, allowAdult: Boolean): List<MangaProviderDescriptor> {
        val disabled = disabledIds.mapTo(HashSet()) { it.lowercase() }
        return all.filter { desc ->
            if (desc.id.lowercase() in disabled) return@filter false
            if (desc.adultOnly && !allowAdult) return@filter false
            true
        }.sortedWith(compareBy<MangaProviderDescriptor> { it.defaultPriorityRank }.thenBy { it.label })
    }

    fun formatFromRaw(raw: String?): MangaFormat {
        val value = raw.orEmpty().lowercase()
        return when {
            value.contains("manhwa") || value.contains("webtoon") -> MangaFormat.MANHWA
            value.contains("manhua") -> MangaFormat.MANHUA
            value.contains("manga") || value.contains("one-shot") || value.contains("one shot") ||
                value.contains("doujinshi") || value.contains("oel") -> MangaFormat.MANGA
            else -> MangaFormat.UNKNOWN
        }
    }

    fun formatFromOriginalLanguage(language: String?): MangaFormat = when (language?.lowercase()) {
        "ko" -> MangaFormat.MANHWA
        "zh" -> MangaFormat.MANHUA
        "ja" -> MangaFormat.MANGA
        else -> MangaFormat.UNKNOWN
    }
}

@Serializable
data class MangaLanguageOption(
    val code: String,
    val label: String
)

object MangaLanguageCatalog {
    const val ALL = "all"
    const val DEFAULT = "en"

    val options: List<MangaLanguageOption> = listOf(
        MangaLanguageOption("en", "English"),
        MangaLanguageOption(ALL, "All Languages"),
        MangaLanguageOption("es", "Spanish"),
        MangaLanguageOption("fr", "French"),
        MangaLanguageOption("pt-br", "Portuguese (BR)"),
        MangaLanguageOption("ja", "Japanese"),
        MangaLanguageOption("ko", "Korean"),
        MangaLanguageOption("zh", "Chinese"),
        MangaLanguageOption("id", "Indonesian"),
        MangaLanguageOption("de", "German"),
        MangaLanguageOption("it", "Italian"),
        MangaLanguageOption("ru", "Russian"),
        MangaLanguageOption("ar", "Arabic"),
        MangaLanguageOption("tr", "Turkish")
    )

    private val extraLabels = mapOf(
        "es-la" to "Spanish (LA)",
        "pt" to "Portuguese",
        "zh-hk" to "Chinese (HK)",
        "zh-ro" to "Chinese (Rom.)",
        "ja-ro" to "Japanese (Rom.)",
        "ko-ro" to "Korean (Rom.)",
        "vi" to "Vietnamese",
        "th" to "Thai",
        "pl" to "Polish",
        "uk" to "Ukrainian"
    )

    fun normalize(code: String?): String {
        val cleaned = code?.trim()?.lowercase().orEmpty()
        return cleaned.ifBlank { DEFAULT }
    }

    fun isAll(code: String?): Boolean =
        normalize(code).let { it == ALL || it == "multi" }

    fun apiQueryCodes(preferredLanguage: String?): List<String> {
        val norm = normalize(preferredLanguage)
        if (isAll(norm)) return emptyList()
        return when (norm) {
            "es" -> listOf("es", "es-la")
            "pt", "pt-br" -> listOf("pt-br", "pt")
            "zh" -> listOf("zh", "zh-hk")
            else -> listOf(norm)
        }
    }

    fun localizationPriority(preferredLanguage: String?): List<String> {
        val norm = normalize(preferredLanguage)
        if (isAll(norm)) return listOf("en", "en-us")
        return when (norm) {
            "en" -> listOf("en", "en-us")
            "es" -> listOf("es", "es-la", "en", "en-us")
            "pt", "pt-br" -> listOf("pt-br", "pt", "en", "en-us")
            "zh" -> listOf("zh", "zh-hk", "en", "en-us")
            else -> listOf(norm, "en", "en-us")
        }
    }

    fun matchesPreferred(chapterLanguage: String?, preferredLanguage: String?): Boolean {
        if (isAll(preferredLanguage)) return true
        val chapterNorm = normalize(chapterLanguage)
        val targets = apiQueryCodes(preferredLanguage)
        return chapterNorm in targets || targets.any { chapterNorm.startsWith("$it-") }
    }

    fun labelOf(code: String?): String {
        val norm = normalize(code)
        options.firstOrNull { it.code == norm }?.let { return it.label }
        extraLabels[norm]?.let { return it }
        val base = norm.substringBefore('-')
        val region = norm.substringAfter('-', "")
        val display = runCatching {
            Locale.forLanguageTag(base).getDisplayLanguage(Locale.ENGLISH)
        }.getOrNull()?.takeIf { it.isNotBlank() && !it.equals(base, ignoreCase = true) }
        if (display != null) {
            return if (region.isNotBlank()) "$display (${region.uppercase()})" else display
        }
        return norm.uppercase()
    }

    fun shortCode(code: String?): String = normalize(code).uppercase()
}

enum class MangaFormatFilter(
    val label: String,
    val format: MangaFormat? = null
) {
    ALL("All Formats"),
    MANGA("Manga", MangaFormat.MANGA),
    MANHWA("Manhwa", MangaFormat.MANHWA),
    MANHUA("Manhua", MangaFormat.MANHUA)
}

enum class MangaStatusFilter(
    val label: String,
    val mangadexValue: String = "",
    val comixValue: String = "",
    val asuraValue: String = "",
    val weebCentralValue: String = ""
) {
    ANY("Any Status"),
    ONGOING("Ongoing", "ongoing", "releasing", "ongoing", "Ongoing"),
    COMPLETED("Completed", "completed", "finished", "completed", "Complete"),
    HIATUS("Hiatus", "hiatus", "on_hiatus", "hiatus", "Hiatus"),
    CANCELLED("Cancelled", "cancelled", "discontinued", "dropped", "Canceled");

    fun matches(rawStatus: String?): Boolean {
        if (this == ANY) return true
        val norm = rawStatus?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty()) return false
        return when (this) {
            ANY -> true
            ONGOING -> norm.contains("ongoing") || norm.contains("releasing") || norm.contains("publishing")
            COMPLETED -> norm.contains("complet") || norm.contains("finished") || norm == "ended"
            HIATUS -> norm.contains("hiatus")
            CANCELLED -> norm.contains("cancel") || norm.contains("discontinu") || norm.contains("drop") || norm.contains("axed")
        }
    }
}

enum class MangaDemographicFilter(
    val label: String,
    val apiValue: String = ""
) {
    ANY("All Audiences"),
    SHOUNEN("Shounen", "shounen"),
    SEINEN("Seinen", "seinen"),
    SHOUJO("Shoujo", "shoujo"),
    JOSEI("Josei", "josei")
}

enum class MangaSort(val label: String) {
    POPULAR("Most Popular"),
    LATEST("Latest Updates"),
    RATING("Top Rated"),
    NEWEST("Newest"),
    TITLE_AZ("A–Z")
}

data class MangaDiscoveryPreset(
    val title: String,
    val subtitle: String,
    val filter: MangaSearchFilter
)

val MANGA_EXACT_YEARS: List<Int> = listOf(2026, 2025, 2024, 2023, 2022, 2021, 2020)

val MANGA_GENRE_OPTIONS: List<String> = listOf(
    "Action", "Adventure", "Fantasy", "Isekai", "Martial Arts", "Romance",
    "Comedy", "Drama", "Ecchi", "Harem", "Reverse Harem", "Supernatural",
    "Psychological", "Mystery", "Horror", "Sci-Fi", "Slice of Life", "Sports",
    "Historical", "School Life", "Reincarnation", "Time Travel", "Magic",
    "Monsters", "Demons", "Vampires", "Mecha", "Thriller", "Tragedy", "Gore",
    "Survival", "Girls' Love", "Boys' Love", "Villainess", "Virtual Reality",
    "Video Games", "Office Workers", "Post-Apocalyptic", "Cooking", "Music",
    "Crime", "Medical", "Police", "Military", "Samurai", "Ninja", "Wuxia",
    "Oneshot", "Doujinshi", "Adaptation", "Full Color", "Long Strip",
    "Award Winning"
)

val ADULT_MANGA_GENRES: List<String> = listOf("Hentai", "Adult", "Erotica", "Smut")

fun isExplicitAdultMangaGenre(genre: String): Boolean =
    ADULT_MANGA_GENRES.any { mangaGenreEquals(it, genre) }

data class MangaSearchFilter(
    val format: MangaFormatFilter = MangaFormatFilter.ALL,
    val genres: List<String> = emptyList(),
    val status: MangaStatusFilter = MangaStatusFilter.ANY,
    val demographic: MangaDemographicFilter = MangaDemographicFilter.ANY,
    val minRating: Double? = null,
    val year: Int? = null,
    val sort: MangaSort = MangaSort.POPULAR
) {
    val activeCount: Int
        get() = genres.size + listOfNotNull(
            format.takeIf { it != MangaFormatFilter.ALL },
            status.takeIf { it != MangaStatusFilter.ANY },
            demographic.takeIf { it != MangaDemographicFilter.ANY },
            minRating,
            year,
            sort.takeIf { it != MangaSort.POPULAR }
        ).size

    val isDefault: Boolean get() = activeCount == 0

    val hasActiveChips: Boolean
        get() = format != MangaFormatFilter.ALL ||
            genres.isNotEmpty() ||
            status != MangaStatusFilter.ANY ||
            demographic != MangaDemographicFilter.ANY ||
            minRating != null ||
            year != null

    fun hasGenre(genre: String): Boolean =
        genres.any { mangaGenreEquals(it, genre) }

    fun toggleGenre(genre: String): MangaSearchFilter {
        val trimmed = genre.trim()
        if (trimmed.isEmpty()) return this
        val next = if (hasGenre(trimmed)) {
            genres.filterNot { mangaGenreEquals(it, trimmed) }
        } else {
            genres + trimmed
        }
        return copy(genres = next)
    }
}

val MANGA_DISCOVERY_PRESETS: List<MangaDiscoveryPreset> = listOf(
    MangaDiscoveryPreset(
        title = "Action Fantasy Manhwa",
        subtitle = "Manhwa · Action + Fantasy",
        filter = MangaSearchFilter(
            format = MangaFormatFilter.MANHWA,
            genres = listOf("Action", "Fantasy"),
            sort = MangaSort.POPULAR
        )
    ),
    MangaDiscoveryPreset(
        title = "Isekai & Reincarnation",
        subtitle = "Isekai + Fantasy · Top Rated",
        filter = MangaSearchFilter(
            genres = listOf("Isekai", "Fantasy"),
            sort = MangaSort.RATING
        )
    ),
    MangaDiscoveryPreset(
        title = "Martial Arts Murim",
        subtitle = "Manhwa · Action + Martial Arts",
        filter = MangaSearchFilter(
            format = MangaFormatFilter.MANHWA,
            genres = listOf("Action", "Martial Arts"),
            sort = MangaSort.POPULAR
        )
    ),
    MangaDiscoveryPreset(
        title = "Top Rated Completed",
        subtitle = "Completed · 8+ · Top Rated",
        filter = MangaSearchFilter(
            status = MangaStatusFilter.COMPLETED,
            minRating = 8.0,
            sort = MangaSort.RATING
        )
    ),
    MangaDiscoveryPreset(
        title = "Dark Psychological",
        subtitle = "Psychological + Mystery",
        filter = MangaSearchFilter(
            genres = listOf("Psychological", "Mystery"),
            sort = MangaSort.RATING
        )
    ),
    MangaDiscoveryPreset(
        title = "Romance & School Life",
        subtitle = "Romance + School Life",
        filter = MangaSearchFilter(
            genres = listOf("Romance", "School Life"),
            sort = MangaSort.POPULAR
        )
    ),
    MangaDiscoveryPreset(
        title = "Popular Shounen Manga",
        subtitle = "Manga · Shounen · Popular",
        filter = MangaSearchFilter(
            format = MangaFormatFilter.MANGA,
            demographic = MangaDemographicFilter.SHOUNEN,
            sort = MangaSort.POPULAR
        )
    ),
    MangaDiscoveryPreset(
        title = "Cozy Slice of Life",
        subtitle = "Slice of Life + Comedy",
        filter = MangaSearchFilter(
            genres = listOf("Slice of Life", "Comedy"),
            sort = MangaSort.RATING
        )
    )
)

fun normalizeMangaGenreToken(value: String): String =
    value.trim().lowercase().replace(Regex("[^a-z0-9]+"), "-")

fun mangaGenreEquals(a: String, b: String): Boolean {
    val na = normalizeMangaGenreToken(a)
    val nb = normalizeMangaGenreToken(b)
    if (na == nb) return true
    if ((na == "sport" && nb == "sports") || (na == "sports" && nb == "sport")) return true
    if ((na == "sci-fi" && nb == "science-fiction") || (na == "science-fiction" && nb == "sci-fi")) return true
    if ((na == "magical-girls" && nb == "mahou-shoujo") || (na == "mahou-shoujo" && nb == "magical-girls")) return true
    if ((na == "girls-love" && nb == "yuri") || (na == "yuri" && nb == "girls-love")) return true
    if ((na == "boys-love" && nb == "yaoi") || (na == "yaoi" && nb == "boys-love")) return true
    return false
}
