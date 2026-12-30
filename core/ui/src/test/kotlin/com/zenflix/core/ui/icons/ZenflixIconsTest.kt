package com.zenflix.core.ui.icons

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenflixIconsTest {

    @Test
    fun allPhosphorVectorsParseCleanly() {
        val all = listOf(
            ZenflixIcons.Home,
            ZenflixIcons.HomeFill,
            ZenflixIcons.Browse,
            ZenflixIcons.BrowseFill,
            ZenflixIcons.Search,
            ZenflixIcons.SearchFill,
            ZenflixIcons.Tonight,
            ZenflixIcons.TonightFill,
            ZenflixIcons.Library,
            ZenflixIcons.LibraryFill,
            ZenflixIcons.Settings,
            ZenflixIcons.SettingsFill,
            ZenflixIcons.ArrowBack,
            ZenflixIcons.UpdateAvailable,
            ZenflixIcons.Play,
            ZenflixIcons.Pause,
            ZenflixIcons.Rewind,
            ZenflixIcons.FastForward,
            ZenflixIcons.SkipNext,
            ZenflixIcons.Brightness,
            ZenflixIcons.Volume,
            ZenflixIcons.Lock,
            ZenflixIcons.LockOpen,
            ZenflixIcons.AspectRatio,
            ZenflixIcons.PictureInPicture,
            ZenflixIcons.HighDefinition,
            ZenflixIcons.Server,
            ZenflixIcons.Subtitles,
            ZenflixIcons.Tune,
            ZenflixIcons.BookmarkAdd,
            ZenflixIcons.Check,
            ZenflixIcons.CheckCircle,
            ZenflixIcons.Heart,
            ZenflixIcons.HeartFill,
            ZenflixIcons.Download,
            ZenflixIcons.Movie,
            ZenflixIcons.Star,
            ZenflixIcons.GridView,
            ZenflixIcons.EyeSlash,
            ZenflixIcons.Add,
            ZenflixIcons.Delete,
            ZenflixIcons.Close,
            ZenflixIcons.Filter,
            ZenflixIcons.Dice,
            ZenflixIcons.BookOpen,
            ZenflixIcons.BookOpenFill,
            ZenflixIcons.CaretLeft,
            ZenflixIcons.CaretRight,
        )

        assertEquals(48, all.size)
        all.forEach { vector ->
            assertEquals("Viewport width mismatch for ${vector.name}", 256f, vector.viewportWidth)
            assertEquals("Viewport height mismatch for ${vector.name}", 256f, vector.viewportHeight)
            assertTrue("Empty vector root for ${vector.name}", vector.root.size > 0)
        }
    }
}
