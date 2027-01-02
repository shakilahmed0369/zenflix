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
            runtimeMinutes = 24,
            rating = 9.0,
            votes = 500_000,
            genreIndices = listOf(0, 3),
            uhd = 0,
            isPlayable = 1
        ),
        TitleCard(
            id = "al202",
            title = "Spirited Away",
            isSeriesFlag = 0,
            anime = 1,
            year = 2001,
            runtimeMinutes = 125,
            rating = 8.6,
            votes = 850_000,
            genres = listOf("Animation", "Adventure", "Fantasy"),
            uhd = 0,
            isPlayable = 1
        ),
        TitleCard(
            id = "tt3",
            title = "Alien",
            isSeriesFlag = 0,
            year = 1979,
            runtimeMinutes = 117,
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
            runtimeMinutes = 86,
            rating = 6.2,
            votes = 12_000,
            genres = listOf("Action", "Thriller"),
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
            listOf("al101", "al202"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.ANIME)).map { it.id }
        )
        assertEquals(
            listOf("al101"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.ANIME_SERIES)).map { it.id }
        )
        assertEquals(
            listOf("al202"),
            applySearchFilters(sampleItems, SearchFilter(type = SearchMediaType.ANIME_FILM)).map { it.id }
        )
    }

    @Test
    fun filtersBySingleAndMultiGenresUsingNamesAndIndexFallback() {
        val sciFi = applySearchFilters(sampleItems, SearchFilter(genres = listOf("sci-fi")), indexGenres)
        assertEquals(listOf("tt1", "tt3"), sciFi.map { it.id })

        val action = applySearchFilters(sampleItems, SearchFilter(genres = listOf("Action")), indexGenres)
        assertEquals(listOf("al101", "tt4"), action.map { it.id })

        val sciFiHorror = applySearchFilters(
            sampleItems,
            SearchFilter(genres = listOf("Sci-Fi", "Horror")),
            indexGenres
        )
        assertEquals(listOf("tt3"), sciFiHorror.map { it.id })

        val toggled = SearchFilter()
            .toggleGenre("Action")
            .toggleGenre("Fantasy")
            .toggleGenre("action")
        assertEquals(listOf("Fantasy"), toggled.genres)
    }

    @Test
    fun filtersByYearRuntimeRatingUhdAndPlayable() {
        val recentPlayable = applySearchFilters(
            sampleItems,
            SearchFilter(yearRange = SearchYearRange.RECENT, playableOnly = true)
        )
        assertEquals(listOf("tt4"), recentPlayable.map { it.id })

        val exactYear2001 = applySearchFilters(
            sampleItems,
            SearchFilter(exactYear = 2001)
        )
        assertEquals(listOf("al202"), exactYear2001.map { it.id })

        val under90 = applySearchFilters(
            sampleItems,
            SearchFilter(runtimeRange = SearchRuntimeRange.UNDER_90)
        )
        assertEquals(listOf("al101", "tt4"), under90.map { it.id })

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
    fun sortsTracksActiveCountAndMapsToBrowseFilter() {
        assertTrue(SearchFilter().isDefault)
        assertEquals(0, SearchFilter().activeCount)

        val custom = SearchFilter(
            type = SearchMediaType.ANIME_FILM,
            genres = listOf("Action", "Fantasy"),
            minRating = 7.0,
            country = "japan",
            language = "ja",
            service = "crunchyroll",
            runtimeRange = SearchRuntimeRange.FEATURE,
            sort = SearchSort.RATING
        )
        assertFalse(custom.isDefault)
        assertEquals(9, custom.activeCount)

        val apiFilter = custom.toBrowseFilter(forQuery = false)
        assertEquals("movie", apiFilter.type)
        assertEquals("anime", apiFilter.cat)
        assertEquals("action,fantasy", apiFilter.genre)
        assertEquals("7", apiFilter.minRating)
        assertEquals("japan", apiFilter.country)
        assertEquals("ja", apiFilter.lang)
        assertEquals("crunchyroll", apiFilter.service)
        assertEquals("l", apiFilter.len)
        assertEquals("rating", apiFilter.sort)

        assertEquals(
            listOf("al101", "tt2", "al202", "tt3", "tt1", "tt4"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.RATING)).map { it.id }
        )
        assertEquals(
            listOf("tt4", "tt2", "tt1", "al101", "al202", "tt3"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.NEWEST)).map { it.id }
        )
        assertEquals(
            listOf("tt3", "al202", "tt1", "al101", "tt2", "tt4"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.POPULAR)).map { it.id }
        )
        assertEquals(
            listOf("tt4", "tt3", "al101", "tt1", "tt2", "al202"),
            applySearchFilters(sampleItems, SearchFilter(sort = SearchSort.TITLE_AZ)).map { it.id }
        )
    }

    @Test
    fun searchUiStatePrefersRemoteSupportsDiscoveryAndFallsBackToInstantResults() {
        val instant = listOf(sampleItems[0])
        val remote = listOf(sampleItems[1], sampleItems[2])

        val defaultBrowseState = SearchUiState(
            query = "",
            defaultBrowseEnabled = true,
            remoteResults = listOf(sampleItems[0]),
            filteredRemoteResults = listOf(sampleItems[0]),
            total = 500,
            remoteOffset = 40,
            hasMoreRemote = true
        )
        assertTrue(defaultBrowseState.isDiscoveryMode)
        assertTrue(defaultBrowseState.canLoadMore)
        assertEquals(listOf("tt1"), defaultBrowseState.displayedResults.map { it.id })

        val discoveryState = SearchUiState(
            query = "",
            filter = SearchFilter(type = SearchMediaType.ANIME, genres = listOf("Fantasy")),
            remoteResults = listOf(sampleItems[3]),
            filteredRemoteResults = listOf(sampleItems[3]),
            total = 120,
            remoteOffset = 40,
            hasMoreRemote = true
        )
        assertTrue(discoveryState.isDiscoveryMode)
        assertTrue(discoveryState.canLoadMore)
        assertEquals(listOf("al202"), discoveryState.displayedResults.map { it.id })
        assertFalse(discoveryState.copy(hasMoreRemote = false).canLoadMore)
        assertFalse(discoveryState.copy(remoteOffset = 120).canLoadMore)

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
            applySearchFilters(listOf(unflaggedAnime, sampleItems[4]), SearchFilter(playableOnly = true)).map { it.id }
        )

        assertTrue("Ecchi" in ANIME_SEARCH_GENRES)
        assertTrue("Harem" in ANIME_SEARCH_GENRES)
        assertTrue("Hentai" in ADULT_SEARCH_GENRES)
        assertTrue("Film Noir" in DEFAULT_SEARCH_GENRES)
        assertEquals("short", SearchMediaType.SHORT.apiType)
    }
}
