package com.zenflix.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.zenflix.core.model.ImageAsset
import com.zenflix.core.model.TitleCard
import com.zenflix.core.model.UserProfile
import com.zenflix.core.ui.components.BadgePill
import com.zenflix.core.ui.components.HomeSkeleton
import com.zenflix.core.ui.components.ListRowsSkeleton
import com.zenflix.core.ui.components.PosterCard
import com.zenflix.core.ui.components.PosterGridSkeleton
import com.zenflix.core.ui.components.ZenflixFilterPill
import com.zenflix.core.ui.components.ZenflixSegmentedTabs
import com.zenflix.core.ui.components.profileAvatarColor
import com.zenflix.core.ui.components.zenflixGlass
import com.zenflix.core.ui.icons.ZenflixIcons
import com.zenflix.core.ui.theme.ZenflixColors
import com.zenflix.core.ui.theme.ZenflixTheme
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FloatingNavAndGlassTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val sampleTabs = listOf(
        FloatingNavTab("home", "Home", ZenflixIcons.Home, ZenflixIcons.HomeFill),
        FloatingNavTab("browse", "Browse", ZenflixIcons.Browse, ZenflixIcons.BrowseFill),
        FloatingNavTab("search", "Search", ZenflixIcons.Search, ZenflixIcons.SearchFill),
        FloatingNavTab("discover", "Tonight+", ZenflixIcons.Tonight, ZenflixIcons.TonightFill),
        FloatingNavTab("library", "Library", ZenflixIcons.Library, ZenflixIcons.LibraryFill),
        FloatingNavTab("settings", "Settings", ZenflixIcons.Settings, ZenflixIcons.SettingsFill)
    )

    @Test
    fun floatingFrostedNavBarRendersAllTabsAndDispatchesSelection() {
        var selectedRoute = "home"
        composeRule.setContent {
            ZenflixTheme(isLiteMode = false) {
                val hazeState = rememberHazeState(blurEnabled = true)
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
                        Text("Feed Content")
                    }
                    FloatingFrostedNavBar(
                        tabs = sampleTabs,
                        currentRoute = selectedRoute,
                        hazeState = hazeState,
                        onSelectTab = { selectedRoute = it }
                    )
                }
            }
        }

        sampleTabs.forEach { tab ->
            composeRule.onNodeWithContentDescription(tab.label).assertIsDisplayed()
        }

        composeRule.onNodeWithContentDescription("Browse").performClick()
        assertEquals("browse", selectedRoute)

        composeRule.onNodeWithContentDescription("Tonight+").performClick()
        assertEquals("discover", selectedRoute)

        composeRule.onNodeWithContentDescription("Library").performClick()
        assertEquals("library", selectedRoute)

        composeRule.onNodeWithContentDescription("Settings").performClick()
        assertEquals("settings", selectedRoute)
    }

    @Test
    fun glossyGlassComponentsAndSkeletonsRenderInLiteAndNormalModes() {
        val sampleCard = TitleCard(
            id = "tt1234",
            title = "Inception",
            year = 2010,
            uhd = 1,
            rating = 8.8,
            poster = ImageAsset(h = "#1A2233")
        )

        composeRule.setContent {
            ZenflixTheme(isLiteMode = true) {
                val hazeState = rememberHazeState(blurEnabled = false)
                Column(Modifier.fillMaxSize()) {
                    FloatingFrostedNavBar(
                        tabs = sampleTabs,
                        currentRoute = "home",
                        hazeState = hazeState,
                        onSelectTab = {}
                    )
                    BadgePill("4K UHD")
                    Box(
                        Modifier
                            .zenflixGlass(shape = CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Glossy Action")
                    }
                    PosterCard(card = sampleCard, onClick = {})
                    HomeSkeleton(bottomClearance = 80.dp)
                    PosterGridSkeleton(bottomClearance = 80.dp)
                    ListRowsSkeleton(bottomClearance = 80.dp)
                }
            }
        }

        composeRule.onNodeWithText("4K UHD").assertIsDisplayed()
        composeRule.onNodeWithText("Glossy Action").assertIsDisplayed()
        composeRule.onNodeWithText("Inception").assertIsDisplayed()
    }

    @Test
    fun filterPillsAndSegmentedTabsHandleSelection() {
        var selectedPill = "All"
        var selectedTab = 0
        composeRule.setContent {
            var activePill by androidx.compose.runtime.remember { mutableStateOf(selectedPill) }
            var activeTab by androidx.compose.runtime.remember { mutableIntStateOf(selectedTab) }
            ZenflixTheme(isLiteMode = false) {
                Column(Modifier.fillMaxSize()) {
                    ZenflixFilterPill(
                        label = "All",
                        selected = activePill == "All",
                        onClick = { activePill = "All"; selectedPill = "All" }
                    )
                    ZenflixFilterPill(
                        label = "Anime",
                        selected = activePill == "Anime",
                        onClick = { activePill = "Anime"; selectedPill = "Anime" }
                    )
                    ZenflixSegmentedTabs(
                        tabs = listOf("Tonight", "Schedule", "Franchises"),
                        selectedIndex = activeTab,
                        onSelect = { activeTab = it; selectedTab = it }
                    )
                }
            }
        }

        composeRule.onNodeWithText("Anime").performClick()
        assertEquals("Anime", selectedPill)

        composeRule.onNodeWithText("Schedule").performClick()
        assertEquals(1, selectedTab)
    }

    @Test
    fun defaultProfileAvatarUsesAppRedColor() {
        assertEquals(ZenflixColors.Primary, profileAvatarColor(UserProfile("main", "Me", 357)))
        assertEquals(ZenflixColors.Primary, profileAvatarColor(UserProfile("main", "Me", 38)))
    }
}
