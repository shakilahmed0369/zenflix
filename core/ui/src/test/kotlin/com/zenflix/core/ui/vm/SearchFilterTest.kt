package com.zenflix.core.ui.vm

import com.zenflix.core.model.TitleCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFilterTest {

    private val indexGenres = listOf("Action", "Drama", "Sci-Fi", "Animation")

    private val sampleItems = listOf(
        TitleCard(
            id = "tt1",
            title = "Blade Runner 2049",
            isSeriesFlag = 0,
            year = 2017,
            rating = 8.0,
            votes = 650_000,
            genres = listOf("Sci-Fi", "Drama"),
            uhd = 1,
            isPlayable = 1
        ),
        TitleCard(
            id = "tt2",
            title = "Dark",
            isSeriesFlag = 1,
            year = 2017,
            rating = 8.7,
            votes = 450_000,
            genres = listOf("Drama", "Mystery"),
            uhd = 1,
            isPlayable = 1
        ),
        TitleCard(
            id = "al101",
            title = "Attack on Titan",
            isSeriesFlag = 1,
            anime = 1,
            year = 2013,
            rating = 9.0,
            votes = 500_000,
            genreIndices = listOf(0, 3),
            uhd = 0,
            isPlayable = 1
        ),
        TitleCard(
            id = "tt3",
            title = "Alien",
            isSeriesFlag = 0,
            year = 1979,
            rating = 8.5,
            votes = 950_000,
            genres = listOf("Sci-Fi", "Horror"),
            uhd = 1,
            isPlayable = 0
        ),
        TitleCard(
            id = "tt4",
            title = "Action Flick",
            isSeriesFlag = 0,
            year = 2025,
            rating = 6.2,
            votes = 12_000,
            genres = listOf("Action"),
            uhd = 0,
            isPlayable = 1
        )
    )

    @Test
    fun filtersByTypeProperly() {
        assertEquals(
            listOf("tt1", "tt3", "tt4"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.FILM)).map { it.id }
        )
        assertEquals(
            listOf("tt2"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.SERIES)).map { it.id }
        )
        assertEquals(
            listOf("al101"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.ANIME)).map { it.id }
        )
    }

    @Test
    fun filtersByGenreUsingNamesAndIndexFallback() {
        val sciFi = applySearchFilters(sampleItems, SearchFilter(genre = "sci-fi"), indexGenres)
        assertEquals(listOf("tt1", "tt3"), sciFi.map { it.id })

        val action = applySearchFilters(sampleItems, SearchFilter(genre = "Action"), indexGenres)
        assertEquals(listOf("al101", "tt4"), action.map { it.id })
    }

    @Test
    fun filtersByYearRatingUhdAndPlayable() {
        val recentPlayable = applySearchFilters(
            sampleItems,
            SearchFilter(yearRange = SearchYearRange.RECENT, playableOnly = true)
        )
        assertEquals(listOf("tt4"), recentPlayable.map { it.id })

        val classicUhd = applySearchFilters(
            sampleItems,
            SearchFilter(yearRange = SearchYearRange.CLASSIC, uhdOnly = true, minRating = 8.0)
        )
        assertEquals(listOf("tt3"), classicUhd.map { it.id })

        val playableUhd8Plus = applySearchFilters(
            sampleItems,
            SearchFilter(minRating = 8.0, uhdOnly = true, playableOnly = true)
        )
        assertEquals(listOf("tt1", "tt2"), playableUhd8Plus.map { it.id })
    }

    @Test
    fun sortsAndTracksActiveCount() {
        assertTrue(SearchFilter().isDefault)
        assertEquals(0, SearchFilter().activeCount)

        val custom = SearchFilter(
            type = SearchMediaType.FILM,
            genre = "Sci-Fi",
            minRating = 7.0,
            uhdOnly = true,
            sort = SearchSort.RATING
        )
        assertFalse(custom.isDefault)
        assertEquals(5, custom.activeCount)

        assertEquals(
            listOf("al101", "tt2", "tt3", "tt1", "tt4"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.RATING)).map { it.id }
        )
        assertEquals(
            listOf("tt4", "tt2", "tt1", "al101", "tt3"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.NEWEST)).map { it.id }
        )
        assertEquals(
            listOf("tt3", "tt1", "al101", "tt2", "tt4"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.POPULAR)).map { it.id }
        )
        assertEquals(
            listOf("tt4", "tt3", "al101", "tt1", "tt2"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.TITLE_AZ)).map { it.id }
        )
    }

    @Test
    fun searchUiStatePrefersRemoteAndFallsBackToInstantResults() {
        val instant = listOf(sampleItems[0])
        val remote = listOf(sampleItems[1], sampleItems[2])

        val loadingState = SearchUiState(query = "dark", isSearching = true)
        assertTrue(loadingState.isSearching)
        assertTrue(loadingState.displayedResults.isEmpty())

        val instantOnlyState = loadingState.copy(
            instantResults = instant,
            filteredInstantResults = instant
        )
        assertEquals(listOf("tt1"), instantOnlyState.displayedResults.map { it.id })

        val loadedState = instantOnlyState.copy(
            remoteResults = remote,
            filteredRemoteResults = remote,
            isSearching = false
        )
        assertEquals(listOf("tt2", "al101"), loadedState.displayedResults.map { it.id })

        val unflaggedAnime = TitleCard(id = "al999", title = "AniList Title", isPlayable = 0, anime = 1)
        assertTrue(unflaggedAnime.isAvailableToPlay)
        assertEquals(
            listOf("al999"),
            applySearchFilters(listOf(unflaggedAnime, sampleItems[3]), SearchFilter(playableOnly = true)).map { it.id }
        )
    }
}
