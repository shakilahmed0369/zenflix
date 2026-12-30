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
            listOf("mangadex", "asurascans", "weebcentral", "mangapill", "mangaread"),
            MangaProviderCatalog.all.map { it.id }
        )
        assertEquals(5, MangaProviderCatalog.all.map { it.id }.distinct().size)
        assertEquals(MangaSourceKind.API, MangaProviderCatalog.find("mangadex")?.kind)
        assertEquals("MangaPill", MangaProviderCatalog.labelOf("mangapill"))
        assertEquals("Custom source", MangaProviderCatalog.labelOf("custom source"))
    }

    @Test
    fun eligibleProvidersRespectDisabledIdsCaseInsensitively() {
        assertEquals(5, MangaProviderCatalog.eligibleProviders(emptySet(), false).size)
        val filtered = MangaProviderCatalog.eligibleProviders(setOf("ASURASCANS", "mangaread"), false)
        assertEquals(listOf("mangadex", "weebcentral", "mangapill"), filtered.map { it.id })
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
}
