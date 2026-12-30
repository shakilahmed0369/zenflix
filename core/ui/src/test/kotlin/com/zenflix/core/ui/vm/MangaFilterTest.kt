package com.zenflix.core.ui.vm

import com.zenflix.core.model.MangaCard
import com.zenflix.core.model.MangaDemographicFilter
import com.zenflix.core.model.MangaFormat
import com.zenflix.core.model.MangaFormatFilter
import com.zenflix.core.model.MangaSearchFilter
import com.zenflix.core.model.MangaSort
import com.zenflix.core.model.MangaStatusFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaFilterTest {

    private val sampleCards = listOf(
        MangaCard(
            providerId = "comix",
            sourceId = "c1",
            title = "Solo Leveling",
            format = MangaFormat.MANHWA,
            status = "Completed",
            rating = 8.9,
            year = 2018,
            tags = listOf("Action", "Fantasy", "Monsters")
        ),
        MangaCard(
            providerId = "mangadex",
            sourceId = "m1",
            title = "Frieren",
            format = MangaFormat.MANGA,
            status = "ongoing",
            year = 2020,
            tags = listOf("Adventure", "Drama", "Fantasy", "Shounen")
        ),
        MangaCard(
            providerId = "asurascans",
            sourceId = "a1",
            title = "Nano Machine",
            format = MangaFormat.MANHWA,
            status = "ongoing",
            rating = 8.4,
            year = 2020,
            tags = listOf("Action", "Martial Arts", "Fantasy")
        ),
        MangaCard(
            providerId = "weebcentral",
            sourceId = "w1",
            title = "Omniscient Reader",
            format = MangaFormat.UNKNOWN,
            status = null,
            tags = emptyList()
        ),
        MangaCard(
            providerId = "mangapill",
            sourceId = "p1",
            title = "Unfiltered Comic",
            format = MangaFormat.UNKNOWN,
            status = null,
            tags = emptyList()
        )
    )

    @Test
    fun filtersByFormatAndMultiGenresAndExcludesUnfilteredFallbackSources() {
        val actionFantasyManhwa = applyMangaFilters(
            sampleCards,
            MangaSearchFilter(
                format = MangaFormatFilter.MANHWA,
                genres = listOf("Action", "Fantasy")
            ),
            trustProviderScoped = true
        ).map { it.sourceId }

        assertEquals(listOf("c1", "a1", "w1"), actionFantasyManhwa)
        assertFalse("p1" in actionFantasyManhwa)
    }

    @Test
    fun filtersByStatusDemographicRatingAndYear() {
        val completed = applyMangaFilters(
            sampleCards,
            MangaSearchFilter(status = MangaStatusFilter.COMPLETED)
        ).map { it.sourceId }
        assertEquals(listOf("c1"), completed)

        val shounen = applyMangaFilters(
            sampleCards,
            MangaSearchFilter(demographic = MangaDemographicFilter.SHOUNEN),
            trustProviderScoped = true
        ).map { it.sourceId }
        assertEquals(listOf("m1", "w1"), shounen)

        val rated8Plus = applyMangaFilters(
            sampleCards,
            MangaSearchFilter(minRating = 8.5)
        ).map { it.sourceId }
        assertEquals(listOf("c1"), rated8Plus)

        val year2020 = applyMangaFilters(
            sampleCards,
            MangaSearchFilter(year = 2020)
        ).map { it.sourceId }
        assertEquals(listOf("m1", "a1"), year2020)
    }

    @Test
    fun sortsByRatingNewestAndTitleAz() {
        val byRating = applyMangaFilters(
            sampleCards.take(3),
            MangaSearchFilter(sort = MangaSort.RATING)
        ).map { it.sourceId }
        assertEquals(listOf("c1", "a1", "m1"), byRating)

        val byAz = applyMangaFilters(
            sampleCards.take(3),
            MangaSearchFilter(sort = MangaSort.TITLE_AZ)
        ).map { it.sourceId }
        assertEquals(listOf("m1", "a1", "c1"), byAz)

        assertTrue(
            MangaBrowseUiState(searchQuery = "", filter = MangaSearchFilter(format = MangaFormatFilter.MANHWA))
                .isFilterOrSearchActive
        )

        val explicitComix = MangaCard(
            providerId = "comix",
            sourceId = "x1",
            title = "Explicit Title",
            format = MangaFormat.MANGA,
            tags = listOf("Adult", "Romance")
        )
        assertEquals(
            listOf("x1"),
            applyMangaFilters(
                listOf(explicitComix, sampleCards[0]),
                MangaSearchFilter(genres = listOf("Hentai")),
                trustProviderScoped = true
            ).map { it.sourceId }
        )
    }
}
