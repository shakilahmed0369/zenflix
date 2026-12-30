package com.zenflix.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaModelsTest {

    @Test
    fun catalogContainsExpectedProvidersInPriorityOrder() {
        assertEquals(
            listOf("mangadex", "comix", "asurascans", "weebcentral", "mangapill", "mangaread"),
            MangaProviderCatalog.all.map { it.id }
        )
        assertEquals(6, MangaProviderCatalog.all.map { it.id }.distinct().size)
        assertEquals(MangaSourceKind.API, MangaProviderCatalog.find("mangadex")?.kind)
        assertEquals(MangaSourceKind.API, MangaProviderCatalog.find("comix")?.kind)
        assertEquals("MangaPill", MangaProviderCatalog.labelOf("mangapill"))
        assertEquals("Custom source", MangaProviderCatalog.labelOf("custom source"))
    }

    @Test
    fun eligibleProvidersRespectDisabledIdsCaseInsensitively() {
        assertEquals(6, MangaProviderCatalog.eligibleProviders(emptySet(), false).size)
        val filtered = MangaProviderCatalog.eligibleProviders(setOf("ASURASCANS", "mangaread"), false)
        assertEquals(listOf("mangadex", "comix", "weebcentral", "mangapill"), filtered.map { it.id })
        assertFalse(filtered.any { it.adultOnly })
        assertTrue(MangaProviderCatalog.selectableProviders(false).none { it.adultOnly })
    }

    @Test
    fun formatDetectionHandlesTypesLanguagesAndReaderModes() {
        assertEquals(MangaFormat.MANHWA, MangaProviderCatalog.formatFromRaw("Manhwa"))
        assertEquals(MangaFormat.MANHWA, MangaProviderCatalog.formatFromRaw("Webtoon"))
        assertEquals(MangaFormat.MANHUA, MangaProviderCatalog.formatFromRaw("manhua"))
        assertEquals(MangaFormat.MANGA, MangaProviderCatalog.formatFromRaw("Manga"))
        assertEquals(MangaFormat.MANGA, MangaProviderCatalog.formatFromRaw("One-Shot"))
        assertEquals(MangaFormat.UNKNOWN, MangaProviderCatalog.formatFromRaw("novel"))

        assertEquals(MangaFormat.MANHWA, MangaProviderCatalog.formatFromOriginalLanguage("ko"))
        assertEquals(MangaFormat.MANHUA, MangaProviderCatalog.formatFromOriginalLanguage("zh"))
        assertEquals(MangaFormat.MANGA, MangaProviderCatalog.formatFromOriginalLanguage("ja"))
        assertEquals(MangaFormat.UNKNOWN, MangaProviderCatalog.formatFromOriginalLanguage("fr"))

        assertEquals(MangaReaderMode.VERTICAL, MangaReaderMode.AUTO.resolvedFor(MangaFormat.MANHWA))
        assertEquals(MangaReaderMode.VERTICAL, MangaReaderMode.AUTO.resolvedFor(MangaFormat.MANHUA))
        assertEquals(MangaReaderMode.PAGED, MangaReaderMode.AUTO.resolvedFor(MangaFormat.MANGA))
        assertEquals(MangaReaderMode.PAGED, MangaReaderMode.PAGED.resolvedFor(MangaFormat.MANHWA))
        assertEquals(MangaReaderMode.VERTICAL, MangaReaderMode.VERTICAL.resolvedFor(MangaFormat.MANGA))
        assertEquals(MangaReaderMode.AUTO, MangaReaderMode.fromKey("unknown"))
        assertEquals(MangaReaderMode.VERTICAL, MangaReaderMode.fromKey("Vertical"))
    }

    @Test
    fun keyCodecRoundTripsUnsafeKeys() {
        val values = listOf(
            "mangadex:dc07afaa-643a-4bf4-a9d0-b21ecc101736",
            "weebcentral:01J76XY7E9FNDZ1DBBM6PBJPFK",
            "asurascans:solo-swordmaster~33.5",
            "mangapill:2-11203000/one-piece-chapter-1203",
            "mangaread:solo-leveling-ragnarok/chapter-78",
            "unicode:한국어/기록"
        )
        values.forEach { value ->
            val encoded = MangaKeyCodec.encode(value)
            assertTrue(encoded.isNotEmpty())
            assertTrue(encoded.all { it in "0123456789abcdef" })
            assertEquals(value, MangaKeyCodec.decode(encoded))
        }
        assertEquals("mangadex:abc", MangaKeyCodec.decode(MangaKeyCodec.encode("mangadex:abc")))
        assertEquals("", MangaKeyCodec.decode(""))
        assertNull(MangaKeyCodec.decode("abc"))
        assertNull(MangaKeyCodec.decode("zz"))
    }

    @Test
    fun mangaLanguageCatalogHandlesMultiLanguageQueryAndLabels() {
        assertEquals("en", MangaLanguageCatalog.normalize(null))
        assertEquals("en", MangaLanguageCatalog.normalize("  "))
        assertEquals("es", MangaLanguageCatalog.normalize(" ES "))

        assertTrue(MangaLanguageCatalog.isAll("all"))
        assertTrue(MangaLanguageCatalog.isAll("multi"))
        assertFalse(MangaLanguageCatalog.isAll("en"))

        assertEquals(emptyList<String>(), MangaLanguageCatalog.apiQueryCodes("all"))
        assertEquals(listOf("es", "es-la"), MangaLanguageCatalog.apiQueryCodes("es"))
        assertEquals(listOf("pt-br", "pt"), MangaLanguageCatalog.apiQueryCodes("pt-br"))
        assertEquals(listOf("fr"), MangaLanguageCatalog.apiQueryCodes("fr"))

        assertTrue(MangaLanguageCatalog.matchesPreferred("es-la", "es"))
        assertTrue(MangaLanguageCatalog.matchesPreferred("fr", "all"))
        assertFalse(MangaLanguageCatalog.matchesPreferred("fr", "en"))

        assertEquals("Spanish", MangaLanguageCatalog.labelOf("es"))
        assertEquals("Spanish (LA)", MangaLanguageCatalog.labelOf("es-la"))
        assertEquals("Georgian", MangaLanguageCatalog.labelOf("ka"))
        assertEquals("Hebrew", MangaLanguageCatalog.labelOf("he"))
        assertEquals("All Languages", MangaLanguageCatalog.labelOf("all"))
        assertEquals("PT-BR", MangaLanguageCatalog.shortCode("pt-br"))
    }

    @Test
    fun mangaSearchFilterTracksGenresActiveCountAndStatusMatching() {
        val initial = MangaSearchFilter()
        assertTrue(initial.isDefault)
        assertEquals(0, initial.activeCount)
        assertFalse(initial.hasActiveChips)

        val toggled = initial
            .toggleGenre("Action")
            .toggleGenre("Fantasy")
            .toggleGenre("action")
        assertEquals(listOf("Fantasy"), toggled.genres)

        val custom = MangaSearchFilter(
            format = MangaFormatFilter.MANHWA,
            genres = listOf("Action", "Martial Arts"),
            status = MangaStatusFilter.ONGOING,
            demographic = MangaDemographicFilter.SHOUNEN,
            minRating = 8.0,
            year = 2024,
            sort = MangaSort.RATING
        )
        assertFalse(custom.isDefault)
        assertTrue(custom.hasActiveChips)
        assertEquals(8, custom.activeCount)

        assertTrue(MangaStatusFilter.ONGOING.matches("Releasing"))
        assertTrue(MangaStatusFilter.COMPLETED.matches("Finished"))
        assertFalse(MangaStatusFilter.COMPLETED.matches("Ongoing"))
    }
}
