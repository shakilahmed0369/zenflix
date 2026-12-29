package com.zenflix.core.ui.vm

import com.zenflix.core.model.HomeRail
import com.zenflix.core.model.ImageAsset
import com.zenflix.core.model.TitleCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFreshnessTest {

    private fun card(id: String, withBackdrop: Boolean = true) = TitleCard(
        id = id,
        title = "Title $id",
        backdrop = if (withBackdrop) ImageAsset(u = "https://img.example.com/$id.jpg") else null
    )

    @Test
    fun titleCardDetectsAdultGenresAndAgeRating() {
        assertTrue(TitleCard(id = "al1", title = "Hentai Title", genres = listOf("Fantasy", "Hentai")).isAdultContent)
        assertTrue(TitleCard(id = "al2", title = "Adult Title", genres = listOf("Adult")).isAdultContent)
        assertTrue(TitleCard(id = "al3", title = "Rated 18", age = 18).isAdultContent)
        assertFalse(TitleCard(id = "al4", title = "Solo Leveling", genres = listOf("Action", "Fantasy")).isAdultContent)
    }

    @Test
    fun buildDailyHeroListRotatesDailyAndDemotesContinueWatching() {
        val curated = listOf(card("tt1"), card("tt2"), card("tt3"))
        val fresh = listOf(HomeRail("r-new-releases", "Latest Releases", listOf(card("tt4"), card("tt3"))))

        val day0 = HomeViewModel.buildDailyHeroList(
            curatedHero = curated,
            freshRails = fresh,
            continueWatchingIds = emptySet(),
            dayBucket = 0L
        )
        val day1 = HomeViewModel.buildDailyHeroList(
            curatedHero = curated,
            freshRails = fresh,
            continueWatchingIds = emptySet(),
            dayBucket = 1L
        )
        assertEquals(listOf("tt1", "tt2", "tt3", "tt4"), day0.map { it.id })
        assertEquals(listOf("tt2", "tt3", "tt4", "tt1"), day1.map { it.id })
        assertNotEquals(day0.first().id, day1.first().id)

        val demoted = HomeViewModel.buildDailyHeroList(
            curatedHero = curated,
            freshRails = fresh,
            continueWatchingIds = setOf("tt1"),
            dayBucket = 0L
        )
        assertEquals("tt1", demoted.last().id)
    }

    @Test
    fun mergeHomeRailsPlacesFreshRailsAfterTrending() {
        val fresh = listOf(
            HomeRail("r-new-releases", "Latest Releases", listOf(card("n1"))),
            HomeRail("r-new-anime", "New & Airing Anime", listOf(card("al1")))
        )
        val curated = listOf(
            HomeRail("r-schedule", "Schedule", listOf(card("s1"))),
            HomeRail("r-trending", "Trending now", listOf(card("t1"))),
            HomeRail("r-top10", "Top 10", listOf(card("p1")))
        )

        val merged = HomeViewModel.mergeHomeRails(fresh, curated)
        assertEquals(
            listOf("r-new-releases", "r-new-anime", "r-schedule", "r-trending", "r-top10"),
            merged.map { it.id }
        )
    }
}
