package com.zenflix.core.data

import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.WatchProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingSelectionTest {

    private fun wp(
        titleId: String,
        episodeKey: String,
        positionMs: Long,
        durationMs: Long,
        isCompleted: Boolean,
        updatedAt: Long
    ) = WatchProgress(
        profileId = "main",
        titleId = titleId,
        episodeKey = episodeKey,
        positionMs = positionMs,
        durationMs = durationMs,
        isCompleted = isCompleted,
        updatedAt = updatedAt,
        titleSnapshot = TitleCard(
            id = titleId,
            title = "Title $titleId",
            kind = if (episodeKey != "m") "tvSeries" else "movie"
        )
    )

    @Test
    fun deduplicatesShowsAndKeepsLatestEpisodePerShow() {
        val rows = listOf(
            wp("showA", "s1e1", 300_000L, 1_400_000L, isCompleted = false, updatedAt = 100L),
            wp("showA", "s1e2", 450_000L, 1_400_000L, isCompleted = false, updatedAt = 300L),
            wp("showB", "s1e1", 120_000L, 1_400_000L, isCompleted = false, updatedAt = 200L)
        )

        val result = UserDataRepository.selectContinueWatching(rows)
        assertEquals(listOf("showA", "showB"), result.map { it.titleId })
        assertEquals("s1e2", result.first().episodeKey)
    }

    @Test
    fun retainsCompletedSeriesEpisodesBetweenEpisodesWhileExcludingCompletedMoviesAndDoneShows() {
        val rows = listOf(
            wp("anime1", "s1e4", 1_400_000L, 1_400_000L, isCompleted = true, updatedAt = 500L),
            wp("movieDone", "m", 5_400_000L, 5_400_000L, isCompleted = true, updatedAt = 450L),
            wp("manualCheck", "s1e1", 1L, 1L, isCompleted = true, updatedAt = 420L),
            wp("doneInLib", "s2e1", 600_000L, 1_400_000L, isCompleted = false, updatedAt = 400L),
            wp("movieActive", "m", 900_000L, 5_400_000L, isCompleted = false, updatedAt = 350L)
        )

        val result = UserDataRepository.selectContinueWatching(rows, doneTitleIds = setOf("doneInLib"))
        assertEquals(listOf("anime1", "movieActive"), result.map { it.titleId })
    }
}
